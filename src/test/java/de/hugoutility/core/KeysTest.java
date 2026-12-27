package de.hugoutility.core;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.junit.jupiter.api.Test;

class KeysTest {
    @Test
    void menuKeyIsTheSameInOurMenuAndInTheControls() {
        KeyMapping controls = new KeyMapping("key.hugoutility.test", InputConstants.KEY_RSHIFT, KeyMapping.Category.MISC);
        Setting.Key own = new Setting.Key("menu", "Open menu", "key.keyboard.right.shift");
        assertEquals("key.keyboard.right.shift", controls.saveString());

        // Key chosen in our menu before 1.9 is taken over.
        own.value = "ctrl+key.keyboard.m";
        assertTrue(Keys.sync(controls, own));
        assertEquals("key.keyboard.m", controls.saveString());
        assertFalse(Keys.sync(controls, own));
        assertTrue(own.ctrl());

        controls.setKey(InputConstants.getKey("key.mouse.4"));
        assertTrue(Keys.sync(controls, own));
        assertEquals("key.mouse.4", own.value);

        own.value = "key.keyboard.p";
        assertTrue(Keys.sync(controls, own));
        assertEquals("key.keyboard.p", controls.saveString());

        // Back to the default in the controls.
        controls.setKey(controls.getDefaultKey());
        assertTrue(Keys.sync(controls, own));
        assertEquals("key.keyboard.right.shift", own.value);

        controls.setKey(InputConstants.UNKNOWN);
        assertTrue(Keys.sync(controls, own));
        assertFalse(own.bound());
    }
}
