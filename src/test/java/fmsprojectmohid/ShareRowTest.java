package fmsprojectmohid;

import javafx.beans.property.StringProperty;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class ShareRowTest {

    private ShareRow instance;

    @BeforeEach
    public void setUp() {
        instance = new ShareRow(
                101L,
                "alice",
                "READ",
                "2026-01-13 10:30"
        );
    }

    @Test
    public void testConstructorAndGetters() {
        assertEquals(101L, instance.getUserId());
        assertEquals("alice", instance.getUsername());
        assertEquals("READ", instance.getPermission());
        assertEquals("2026-01-13 10:30", instance.getCreatedAt());
    }

    @Test
    public void testJavaFxPropertiesNotNull() {
        StringProperty userProp = instance.usernameProperty();
        StringProperty permProp = instance.permissionProperty();
        StringProperty createdProp = instance.createdAtProperty();

        assertNotNull(userProp);
        assertNotNull(permProp);
        assertNotNull(createdProp);
    }

    @Test
    public void testPropertyValuesMatchGetters() {
        assertEquals(instance.getUsername(), instance.usernameProperty().get());
        assertEquals(instance.getPermission(), instance.permissionProperty().get());
        assertEquals(instance.getCreatedAt(), instance.createdAtProperty().get());
    }

    @Test
    public void testPropertyUpdateReflectsGetter() {
        instance.usernameProperty().set("bob");
        instance.permissionProperty().set("WRITE");
        instance.createdAtProperty().set("2026-02-01 09:00");

        assertEquals("bob", instance.getUsername());
        assertEquals("WRITE", instance.getPermission());
        assertEquals("2026-02-01 09:00", instance.getCreatedAt());
    }
}
