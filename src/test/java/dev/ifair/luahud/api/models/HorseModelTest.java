package dev.ifair.luahud.api.models;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HorseModelTest {
    @Test void movementSpeedUsesBlocksPerSecondOnOrdinaryGround() {
        assertEquals(9.714, HorseModel.movementSpeed(0.225), 0.001);
    }

    @Test void jumpHeightUsesVanillaGravityAndDrag() {
        assertEquals(1.153, HorseModel.jumpHeight(0.4, 0.08), 0.001);
        assertEquals(5.920, HorseModel.jumpHeight(1.0, 0.08), 0.001);
        assertTrue(HorseModel.jumpHeight(0.4, 0.04) > HorseModel.jumpHeight(0.4, 0.08));
        assertEquals(Double.POSITIVE_INFINITY, HorseModel.jumpHeight(0.4, -0.08));
    }
}
