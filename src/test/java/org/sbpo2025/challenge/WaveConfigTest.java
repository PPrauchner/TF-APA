package org.sbpo2025.challenge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Properties;
import org.junit.jupiter.api.Test;

class WaveConfigTest {

    @Test
    void defaultsAreTheOfficialOnes() {
        WaveConfig config = WaveConfig.fromProperties(new Properties());

        assertEquals(600_000, config.timeLimitMillis());
        assertEquals(15_000, config.reserveMillis());
        assertEquals(WaveConfig.DEFAULT_SEED, config.seed());
        assertEquals(WaveConfig.PhaseOne.AISLES, config.phaseOne());
        assertEquals(WaveConfig.PhaseTwo.ON, config.phaseTwo());
    }

    @Test
    void propertiesOverrideTheDefaults() {
        Properties properties = new Properties();
        properties.setProperty("wave.timeLimitSeconds", "20");
        properties.setProperty("wave.reserveSeconds", "2");
        properties.setProperty("wave.seed", "7");
        properties.setProperty("wave.phaseOne", "orders");
        properties.setProperty("wave.phaseTwo", "fail");

        WaveConfig config = WaveConfig.fromProperties(properties);

        assertEquals(20_000, config.timeLimitMillis());
        assertEquals(2_000, config.reserveMillis());
        assertEquals(7, config.seed());
        assertEquals(WaveConfig.PhaseOne.ORDERS, config.phaseOne());
        assertEquals(WaveConfig.PhaseTwo.FAIL, config.phaseTwo());
    }

    @Test
    void effectiveConfigurationListsEveryProperty() {
        String text = WaveConfig.fromProperties(new Properties()).describe();

        for (String key : new String[] {
            "wave.timeLimitSeconds=600", "wave.reserveSeconds=15", "wave.seed=", "wave.phaseOne=aisles", "wave.phaseTwo=on"
        }) {
            assertTrue(text.contains(key), key + " missing in: " + text);
        }
    }

    @Test
    void invalidValueIsRejectedNamingTheProperty() {
        Properties properties = new Properties();
        properties.setProperty("wave.phaseTwo", "maybe");

        IllegalArgumentException error =
                assertThrows(IllegalArgumentException.class, () -> WaveConfig.fromProperties(properties));
        assertTrue(error.getMessage().contains("wave.phaseTwo"));
    }
}
