package com.odolog.app.transfer;

import com.odolog.app.common.mail.MailKind;
import com.odolog.app.common.mail.MailOutbox;
import com.odolog.app.user.domain.Language;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration;
import org.springframework.core.task.TaskExecutor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * 차량 이전 요청 메일. 받는 사람의 가입 여부와 무관하게 같은 메일(가입은 링크를 연 뒤)
 * 언어는 보내는 주인의 설정. 커밋 후 다른 스레드에서 발송, 실패는 로그로만
 * 제목은 고정. 사용자가 정한 닉네임을 제목에 실으면 우리 주소로 나가는 피싱 문구가 됨
 */
@Component
public class VehicleTransferMailer {

    private static final Logger log = LoggerFactory.getLogger(VehicleTransferMailer.class);

    private final MailOutbox outbox;
    private final TaskExecutor taskExecutor;
    private final String baseUrl;
    private final String from;
    /** 발송 실패 시 링크를 로그에. 메일 설정 없는 로컬·E2E 용. 운영은 꺼짐 */
    private final boolean logLinkOnFailure;

    public VehicleTransferMailer(MailOutbox outbox,
                                   @Qualifier(TaskExecutionAutoConfiguration.APPLICATION_TASK_EXECUTOR_BEAN_NAME) TaskExecutor taskExecutor,
                                   @Value("${odolog.app.base-url}") String baseUrl,
                                   @Value("${odolog.mail.from:${spring.mail.username:}}") String from,
                                   @Value("${odolog.mail.log-link-on-failure:false}") boolean logLinkOnFailure) {
        this.outbox = outbox;
        this.taskExecutor = taskExecutor;
        this.baseUrl = baseUrl;
        this.from = from;
        this.logLinkOnFailure = logLinkOnFailure;
    }

    /** 서비스 전체의 하루 한도. 가득 찼으면 429. 요청을 받을 때 먼저 */
    public void requireCapacity() {
        outbox.requireCapacity(MailKind.VEHICLE_TRANSFER);
    }

    public void sendRequest(String email, String token, String ownerNickname, String vehicleName,
                               int validDays, Language language) {
        String link = acceptLink(token);
        dispatch(compose(email, link, ownerNickname, vehicleName, validDays, language), email, link);
    }

    SimpleMailMessage compose(String email, String link, String ownerNickname, String vehicleName,
                              int validDays, Language language) {
        // switch 식. 언어가 늘면 여기서 컴파일이 깨져 빈 메일이 나가지 않음
        Mail mail = switch (language) {
            case EN -> new Mail(
                    "[OdoLog] Vehicle transfer request",
                    """
                    %s wants to hand over %s to you on OdoLog.

                    Open the link below and log in (or sign up) to see what you will receive, then accept.
                    %s

                    The link works for %d days and only once.
                    If you don't know this person, ignore this email. Nothing changes until you accept.
                    """.formatted(ownerNickname, vehicleName, link, validDays));
            case KO -> new Mail(
                    "[오도로그] 차량 이전 요청",
                    """
                    %s 님이 오도로그에서 %s 을(를) 넘기려고 합니다.

                    아래 링크를 열고 로그인(계정이 없으면 가입)하면 받을 내용을 보고 수락할 수 있습니다.
                    %s

                    이 링크는 %d일 동안만 쓸 수 있고, 한 번 쓰면 사라집니다.
                    모르는 사람이라면 이 메일을 무시하세요. 수락하기 전에는 아무것도 바뀌지 않습니다.
                    """.formatted(ownerNickname, vehicleName, link, validDays));
            case JA -> new Mail(
                    "[OdoLog] 車の引き継ぎのお願い",
                    """
                    %s さんが OdoLog で %s を引き継ごうとしています。

                    下のリンクを開いてログイン（アカウントがなければ登録）すると、受け取る内容を確認して承諾できます。
                    %s

                    このリンクは%d日間有効で、一度しか使えません。
                    心当たりがない場合は、このメールを無視してください。承諾するまで何も変わりません。
                    """.formatted(ownerNickname, vehicleName, link, validDays));
            case ZH -> new Mail(
                    "[OdoLog] 车辆转移请求",
                    """
                    %s 想在 OdoLog 上把 %s 转移给你。

                    打开下面的链接并登录（没有账户请先注册），即可查看将收到的内容并接受。
                    %s

                    该链接 %d 天内有效，且只能使用一次。
                    如果你不认识此人，请忽略此邮件。接受之前不会有任何变化。
                    """.formatted(ownerNickname, vehicleName, link, validDays));
        };

        SimpleMailMessage message = new SimpleMailMessage();
        // from 은 MAIL_FROM, 없으면 로그인 이름. 둘 다 비면 메일 서버가 로그인 계정으로 채움
        if (!from.isBlank()) {
            message.setFrom(from);
        }
        message.setTo(email);
        message.setSubject(mail.subject());
        message.setText(mail.text());
        return message;
    }

    private record Mail(String subject, String text) {
    }

    private String acceptLink(String token) {
        return baseUrl + "/vehicle-transfers/accept?token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
    }

    /** 트랜잭션 안이면 커밋 후 실행기로 */
    private void dispatch(SimpleMailMessage message, String email, String link) {
        Runnable delivery = () -> deliver(message, email, link);

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    taskExecutor.execute(delivery);
                }
            });
        } else {
            taskExecutor.execute(delivery);
        }
    }

    private void deliver(SimpleMailMessage message, String email, String link) {
        try {
            outbox.send(MailKind.VEHICLE_TRANSFER, message);
        } catch (RuntimeException e) {
            log.error("차량 이전 메일 발송 실패. 메일 설정을 확인하세요.", e);
            // 받는 주소를 같이 남김. E2E 가 자기 링크를 이 줄에서 찾음
            if (logLinkOnFailure) {
                log.warn("[개발용] 보내지 못한 차량 이전 링크 ({}): {}", email, link);
            }
        }
    }
}
