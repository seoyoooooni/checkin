package com.pulsein.stats;

import static com.pulsein.attendance.AttendanceStatus.ABSENT;
import static com.pulsein.attendance.AttendanceStatus.LATE;
import static com.pulsein.attendance.AttendanceStatus.PRESENT;
import static com.pulsein.attendance.AttendanceStatus.SUSPICIOUS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pulsein.common.ApiException;
import com.pulsein.stats.AttendancePolicy.Risk;
import java.util.List;
import org.junit.jupiter.api.Test;

class StandingTest {

    private final AttendancePolicy policy = new AttendancePolicy(4, 3);

    @Test
    void 지각_세_번은_결석_한_번으로_친다() {
        Standing s = Standing.of(List.of(LATE, LATE, LATE, ABSENT, PRESENT), policy);

        assertThat(s.effectiveAbsences()).isEqualTo(2);
        assertThat(s.remaining()).isEqualTo(2);
        assertThat(s.risk()).isEqualTo(Risk.SAFE);
        assertThat(s.rate()).isEqualTo(80);
    }

    @Test
    void 한_번만_더_결석하면_F면_경고다() {
        Standing s = Standing.of(List.of(ABSENT, ABSENT, ABSENT, PRESENT), policy);

        assertThat(s.remaining()).isEqualTo(1);
        assertThat(s.risk()).isEqualTo(Risk.WARNING);
    }

    @Test
    void 기준에_닿으면_F다() {
        Standing s = Standing.of(List.of(ABSENT, ABSENT, ABSENT, LATE, LATE, LATE), policy);

        assertThat(s.effectiveAbsences()).isEqualTo(4);
        assertThat(s.remaining()).isZero();
        assertThat(s.risk()).isEqualTo(Risk.FAIL);
    }

    @Test
    void 지각_환산을_끄면_지각은_결석이_아니다() {
        Standing s = Standing.of(List.of(LATE, LATE, LATE, LATE, LATE, LATE), new AttendancePolicy(4, 0));

        assertThat(s.effectiveAbsences()).isZero();
        assertThat(s.risk()).isEqualTo(Risk.SAFE);
    }

    @Test
    void 의심은_결석으로_세지_않고_따로_센다() {
        Standing s = Standing.of(List.of(SUSPICIOUS, PRESENT), policy);

        assertThat(s.suspicious()).isEqualTo(1);
        assertThat(s.effectiveAbsences()).isZero();
        assertThat(s.rate()).isEqualTo(50);
    }

    @Test
    void 수업이_없으면_출석률은_100이다() {
        assertThat(Standing.of(List.of(), policy).rate()).isEqualTo(100);
    }

    @Test
    void 기준_범위를_벗어나면_거절한다() {
        assertThatThrownBy(() -> AttendancePolicy.validated(0, 3)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> AttendancePolicy.validated(4, -1)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> AttendancePolicy.validated(null, 3)).isInstanceOf(ApiException.class);
        assertThat(AttendancePolicy.validated(5, 0)).isEqualTo(new AttendancePolicy(5, 0));
    }
}
