package fmsprojectmohid;

import javafx.beans.property.StringProperty;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class SharedFileRecordTest {

    private SharedFileRecord instance;

    @BeforeEach
    public void setUp() {
        instance = new SharedFileRecord(
                2001,
                "shared.txt",
                "mohid",
                "READ",
                "2026-01-13 11:00"
        );
    }

    @Test
    public void testConstructorAndGetters() {
        assertEquals(2001, instance.getRemoteFileId());
        assertEquals("shared.txt", instance.getFileName());
        assertEquals("mohid", instance.getOwner());
        assertEquals("READ", instance.getPermission());
        assertEquals("2026-01-13 11:00", instance.getUpdatedAt());
    }

    @Test
    public void testJavaFxPropertiesNotNull() {
        StringProperty nameProp = instance.fileNameProperty();
        StringProperty ownerProp = instance.ownerProperty();
        StringProperty permProp = instance.permissionProperty();
        StringProperty updatedProp = instance.updatedAtProperty();

        assertNotNull(nameProp);
        assertNotNull(ownerProp);
        assertNotNull(permProp);
        assertNotNull(updatedProp);
    }

    @Test
    public void testPropertyValuesMatchGetters() {
        assertEquals(instance.getFileName(), instance.fileNameProperty().get());
        assertEquals(instance.getOwner(), instance.ownerProperty().get());
        assertEquals(instance.getPermission(), instance.permissionProperty().get());
        assertEquals(instance.getUpdatedAt(), instance.updatedAtProperty().get());
    }

    @Test
    public void testPropertyUpdateReflectsGetter() {
        instance.fileNameProperty().set("updated.txt");
        instance.ownerProperty().set("ali");
        instance.permissionProperty().set("WRITE");
        instance.updatedAtProperty().set("2026-02-01 09:30");

        assertEquals("updated.txt", instance.getFileName());
        assertEquals("ali", instance.getOwner());
        assertEquals("WRITE", instance.getPermission());
        assertEquals("2026-02-01 09:30", instance.getUpdatedAt());
    }
}
