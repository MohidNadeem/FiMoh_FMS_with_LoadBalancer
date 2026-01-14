package fmsprojectmohid;

import javafx.beans.property.IntegerProperty;
import javafx.beans.property.StringProperty;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class FileRecordTest {

    private FileRecord instance;

    @BeforeEach
    public void setUp() {
        instance = new FileRecord(
                1,
                "test.txt",
                "mohid",
                "2026-01-13",
                "hello world"
        );
    }

    @Test
    public void testConstructorAndGetters() {
        assertEquals(1, instance.getId());
        assertEquals("test.txt", instance.getFileName());
        assertEquals("mohid", instance.getModifiedBy());
        assertEquals("2026-01-13", instance.getModifiedOn());
        assertEquals("hello world", instance.getContent());
    }

    @Test
    public void testJavaFxPropertiesNotNull() {
        IntegerProperty idProp = instance.idProperty();
        StringProperty nameProp = instance.fileNameProperty();
        StringProperty modByProp = instance.modifiedByProperty();
        StringProperty modOnProp = instance.modifiedOnProperty();
        StringProperty contentProp = instance.contentProperty();

        assertNotNull(idProp);
        assertNotNull(nameProp);
        assertNotNull(modByProp);
        assertNotNull(modOnProp);
        assertNotNull(contentProp);
    }

    @Test
    public void testPropertyValuesMatchGetters() {
        assertEquals(instance.getId(), instance.idProperty().get());
        assertEquals(instance.getFileName(), instance.fileNameProperty().get());
        assertEquals(instance.getModifiedBy(), instance.modifiedByProperty().get());
        assertEquals(instance.getModifiedOn(), instance.modifiedOnProperty().get());
        assertEquals(instance.getContent(), instance.contentProperty().get());
    }

    @Test
    public void testSettersUpdateValues() {
        instance.setFileName("new.txt");
        instance.setModifiedBy("ali");
        instance.setModifiedOn("2026-02-01");
        instance.setContent("updated");

        assertEquals("new.txt", instance.getFileName());
        assertEquals("ali", instance.getModifiedBy());
        assertEquals("2026-02-01", instance.getModifiedOn());
        assertEquals("updated", instance.getContent());
    }

    @Test
    public void testNullInputsAreConvertedToEmptyStrings() {
        FileRecord r = new FileRecord(2, null, null, null, null);

        assertEquals("", r.getFileName());
        assertEquals("", r.getModifiedBy());
        assertEquals("", r.getModifiedOn());
        assertEquals("", r.getContent());
    }
}
