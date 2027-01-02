package com.odolog.app.transfer;

import com.odolog.app.common.mail.MailOutboxes;
import com.odolog.app.user.domain.Language;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/** 차량 이전 메일의 내용과 링크 */
class VehicleTransferMailerTest {

    private final JavaMailSender mailSender = mock(JavaMailSender.class);
    private final List<Runnable> queued = new ArrayList<>();
    private final VehicleTransferMailer mailer = new VehicleTransferMailer(
            MailOutboxes.unlimited(mailSender), queued::add, "http://localhost:5173", "", false);

    @Test
    @DisplayName("모든 언어의 본문에 닉네임·차 이름·링크·일수가 실리고, 제목에는 사용자가 정한 글이 없다")
    void composesEveryLanguage() {
        for (Language language : Language.values()) {
            SimpleMailMessage message = mailer.compose("to@odolog.com", "https://link", "Owner", "Kia Ray", 7, language);

            assertThat(message.getSubject()).as(language.name()).isNotBlank().doesNotContain("Owner", "Kia Ray");
            assertThat(message.getText()).as(language.name()).contains("Owner", "Kia Ray", "https://link", "7");
        }
    }

    @Test
    @DisplayName("링크는 이전 수락 화면을 가리키고, 발송은 다른 스레드에 맡긴다")
    void linksToAcceptPage() {
        mailer.sendRequest("to@odolog.com", "a+b", "주인", "기아 레이", 7, Language.KO);
        assertThat(queued).hasSize(1);

        queued.get(0).run();
        verify(mailSender).send(org.mockito.ArgumentMatchers.argThat((SimpleMailMessage message) ->
                message.getText().contains("http://localhost:5173/vehicle-transfers/accept?token=a%2Bb")));
    }
}
