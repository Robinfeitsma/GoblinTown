package dev.goblintown.sim;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** docs/11 §Absence → ticks: offline tuning lives in data/economy.json (H5). */
class BalanceOfflineTest {

    @Test
    void realTableCarriesTheDocs11Values() {
        Balance balance = TestSupport.balance();
        // docs/11: threshold 5 min, cap 7 days — in ticks at 60 Hz
        assertThat(balance.reportThresholdTicks()).isEqualTo(5L * 60 * Balance.TICKS_PER_SECOND);
        assertThat(balance.absenceCapTicks()).isEqualTo(7L * 24 * 3600 * Balance.TICKS_PER_SECOND);
    }

    @Test
    void missingBlockFailsOnUseNotOnLoad() {
        Balance synthetic = Balance.of(raw(null));
        assertThatThrownBy(synthetic::absenceCapTicks).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void inconsistentValuesAreRejectedAtLoad() {
        assertThatThrownBy(() -> Balance.of(raw(new Balance.Offline(600, 300))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Balance.of(raw(new Balance.Offline(-1, 300))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Balance.of(raw(new Balance.Offline(0, 400L * 24 * 3600))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Balance.Raw raw(Balance.Offline offline) {
        Balance.Raw raw = new Balance.Raw();
        raw.resources = List.of(new Balance.ResourceDef("wood", 100));
        raw.roles = List.of(new Balance.RoleDef("gatherer", "wood", 1, 1, 10, 1));
        raw.offline = offline;
        return raw;
    }
}
