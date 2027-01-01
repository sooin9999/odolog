package com.odolog.app.renewal.domain;

import com.odolog.app.common.exception.type.InvalidRequestException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RenewalTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 1);

    private Renewal renewal(LocalDate dueDate, Integer repeatMonths) {
        return new Renewal(null, RenewalKind.INSURANCE, null, dueDate, repeatMonths);
    }

    @Test
    @DisplayName("마감일 당일은 아직 지나지 않았고, 다음 날부터 지남이다")
    void overdueFromNextDay() {
        assertThat(renewal(TODAY, 12).isOverdue(TODAY)).isFalse();
        assertThat(renewal(TODAY, 12).isDueSoon(TODAY)).isTrue();
        assertThat(renewal(TODAY.minusDays(1), 12).isOverdue(TODAY)).isTrue();
        assertThat(renewal(TODAY.minusDays(1), 12).isDueSoon(TODAY)).isFalse();
    }

    @Test
    @DisplayName("곧은 한 달 전부터다")
    void dueSoonWithinAMonth() {
        assertThat(renewal(TODAY.plusMonths(1), 12).isDueSoon(TODAY)).isTrue();
        assertThat(renewal(TODAY.plusMonths(1).plusDays(1), 12).isDueSoon(TODAY)).isFalse();
        // 한 번뿐인 일도 같음
        assertThat(renewal(TODAY.plusMonths(1), null).isDueSoon(TODAY)).isTrue();
    }

    @Test
    @DisplayName("매달 돌아오는 일은 주기의 마지막 1/5 만 곧이다")
    void shortRepeatNarrowsSoon() {
        // 9/1 ~ 10/1 의 30일 중 마지막 6일. 10/1 마감이면 9/25 부터
        LocalDate due = LocalDate.of(2026, 10, 1);
        assertThat(renewal(due, 1).isDueSoon(LocalDate.of(2026, 9, 24))).isFalse();
        assertThat(renewal(due, 1).isDueSoon(LocalDate.of(2026, 9, 25))).isTrue();
    }

    @Test
    @DisplayName("남은 날은 지났으면 음수다")
    void remainingDays() {
        assertThat(renewal(TODAY.plusDays(10), 12).remainingDays(TODAY)).isEqualTo(10);
        assertThat(renewal(TODAY.minusDays(3), 12).remainingDays(TODAY)).isEqualTo(-3);
    }

    @Test
    @DisplayName("했음은 반복 개월만큼 넘기고, 오래 밀렸으면 오늘 뒤가 될 때까지 넘긴다")
    void completeAdvancesPastToday() {
        Renewal early = renewal(TODAY.plusDays(5), 12);
        early.complete(TODAY);
        assertThat(early.getDueDate()).isEqualTo(TODAY.plusDays(5).plusYears(1));

        // 2년 밀린 검사. 한 번만 넘기면 여전히 지남
        Renewal late = renewal(LocalDate.of(2024, 6, 30), 12);
        late.complete(TODAY);
        assertThat(late.getDueDate()).isEqualTo(LocalDate.of(2027, 6, 30));
    }

    @Test
    @DisplayName("말일 마감은 배수로 더해 다음 달들에서도 말일을 지킨다")
    void completeKeepsMonthEnd() {
        // 1/31 + 1개월씩 이어 더하면 2/28 → 3/28 로 줄어듦
        Renewal monthly = renewal(LocalDate.of(2026, 1, 31), 1);
        monthly.complete(LocalDate.of(2026, 3, 1));
        assertThat(monthly.getDueDate()).isEqualTo(LocalDate.of(2026, 3, 31));
    }

    @Test
    @DisplayName("짧은 달에서 줄어든 마감은 긴 달에서 원래 날로 돌아온다")
    void completeRestoresIntendedDay() {
        Renewal monthly = renewal(LocalDate.of(2027, 1, 31), 1);
        List<LocalDate> dues = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            monthly.complete(monthly.getDueDate());
            dues.add(monthly.getDueDate());
        }
        assertThat(dues).containsExactly(LocalDate.of(2027, 2, 28), LocalDate.of(2027, 3, 31),
                LocalDate.of(2027, 4, 30), LocalDate.of(2027, 5, 31));
        assertThat(monthly.getIntendedDay()).isNull();

        // 3/29 에 누르면 3/31 이 아직 남음. 줄어든 28일로 견주면 3월을 건너뜀
        Renewal late = renewal(LocalDate.of(2027, 1, 31), 1);
        late.complete(LocalDate.of(2027, 1, 31));
        late.complete(LocalDate.of(2027, 3, 29));
        assertThat(late.getDueDate()).isEqualTo(LocalDate.of(2027, 3, 31));

        // 윤년의 2월 29일. 해마다
        Renewal yearly = renewal(LocalDate.of(2028, 2, 29), 12);
        yearly.complete(LocalDate.of(2028, 2, 29));
        assertThat(yearly.getDueDate()).isEqualTo(LocalDate.of(2029, 2, 28));
        yearly.complete(LocalDate.of(2031, 3, 1));
        assertThat(yearly.getDueDate()).isEqualTo(LocalDate.of(2032, 2, 29));
    }

    @Test
    @DisplayName("이름만 고치면 원래 날을 기억하고, 마감일을 새로 적으면 그날이 원래 날이다")
    void changeKeepsOrResetsIntendedDay() {
        Renewal monthly = renewal(LocalDate.of(2027, 1, 31), 1);
        monthly.complete(LocalDate.of(2027, 1, 31));

        monthly.change(RenewalKind.INSURANCE, "이름만", LocalDate.of(2027, 2, 28), 1);
        assertThat(monthly.getIntendedDay()).isEqualTo(31);

        monthly.change(RenewalKind.INSURANCE, "이름만", LocalDate.of(2027, 2, 20), 1);
        monthly.complete(LocalDate.of(2027, 2, 20));
        assertThat(monthly.getDueDate()).isEqualTo(LocalDate.of(2027, 3, 20));
    }

    @Test
    @DisplayName("가져온 원래 날은 말일 마감보다 뒤일 때만 받는다")
    void restoreIntendedDayRejectsNonsense() {
        Renewal monthEnd = renewal(LocalDate.of(2027, 2, 28), 1);
        monthEnd.restoreIntendedDay(31);
        assertThat(monthEnd.getIntendedDay()).isEqualTo(31);
        monthEnd.restoreIntendedDay(28);
        assertThat(monthEnd.getIntendedDay()).isNull();

        Renewal middle = renewal(LocalDate.of(2027, 2, 15), 1);
        middle.restoreIntendedDay(31);
        assertThat(middle.getIntendedDay()).isNull();
    }

    @Test
    @DisplayName("기타는 이름이 필요하고, 나머지는 빈 이름을 null 로 둔다")
    void cleanName() {
        assertThat(Renewal.cleanName(RenewalKind.TAX, "  ")).isNull();
        assertThat(Renewal.cleanName(RenewalKind.OTHER, " 리스 만기 ")).isEqualTo("리스 만기");
        assertThatThrownBy(() -> Renewal.cleanName(RenewalKind.OTHER, null))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> Renewal.cleanName(RenewalKind.OTHER, "　"))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    @DisplayName("마감일은 1900년부터 30년 뒤까지다")
    void dueDateRange() {
        Renewal.rejectOutOfRange(TODAY, TODAY.minusYears(1), "dueDate");
        Renewal.rejectOutOfRange(TODAY, TODAY.plusYears(30), "dueDate");
        assertThatThrownBy(() -> Renewal.rejectOutOfRange(TODAY, TODAY.plusYears(30).plusDays(1), "dueDate"))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> Renewal.rejectOutOfRange(TODAY, LocalDate.of(1899, 12, 31), "dueDate"))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    @DisplayName("한 번뿐인 일에 했음을 부르면 서버 불변식 위반 — 서비스가 그 경우 지운다")
    void oneTimeCannotComplete() {
        Renewal once = renewal(TODAY.plusDays(5), null);
        assertThatThrownBy(() -> once.complete(TODAY)).isInstanceOf(IllegalStateException.class);
        assertThat(once.getDueDate()).isEqualTo(TODAY.plusDays(5));
    }

    @Test
    @DisplayName("기타의 빈 문자열 이름도 400 이고 칸 이름은 name 이다")
    void cleanNameEmptyOther() {
        assertThatThrownBy(() -> Renewal.cleanName(RenewalKind.OTHER, ""))
                .isInstanceOfSatisfying(InvalidRequestException.class, e -> assertThat(e.getField()).isEqualTo("name"));
        assertThat(Renewal.cleanName(RenewalKind.INSPECTION, null)).isNull();
        assertThat(Renewal.cleanName(RenewalKind.INSURANCE, " 자동차보험 ")).isEqualTo("자동차보험");
    }
}
