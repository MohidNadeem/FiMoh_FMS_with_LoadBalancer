package fmsprojectmohid;

import javafx.beans.property.StringProperty;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class UserTest {

    @Test
    void constructor_setsUsernameAndRole_andPropertiesNotNull() {
        User u = new User("mohid", "ADMIN");

        assertNotNull(u.usernameProperty());
        assertNotNull(u.roleProperty());

        assertEquals("mohid", u.getUsername());
        assertEquals("ADMIN", u.getRole());

        assertEquals("mohid", u.usernameProperty().get());
        assertEquals("ADMIN", u.roleProperty().get());
    }

    @Test
    void usernameProperty_whenChanged_updatesGetter() {
        User u = new User("mohid", "ADMIN");

        u.usernameProperty().set("ali");

        assertEquals("ali", u.getUsername());
    }

    @Test
    void roleProperty_whenChanged_updatesGetter() {
        User u = new User("mohid", "ADMIN");

        u.roleProperty().set("USER");

        assertEquals("USER", u.getRole());
    }

    @Test
    void properties_areStableReferences() {
        User u = new User("mohid", "ADMIN");

        StringProperty p1 = u.usernameProperty();
        StringProperty p2 = u.usernameProperty();

        assertSame(p1, p2, "usernameProperty() should return the same property object");
    }

    @Test
    void toString_containsUsernameAndRole() {
        User u = new User("mohid", "ADMIN");

        String s = u.toString();
        assertNotNull(s);

        // Don't enforce exact formatting, just meaningful content
        assertTrue(s.toLowerCase().contains("mohid"));
        assertTrue(s.toUpperCase().contains("ADMIN"));
    }

    /**
     * Optional: Only keep this test if your User class has setters:
     * setUsername(String) and setRole(String).
     * If you do NOT have setters, delete this test.
     */
    @Test
    void setters_updateProperties_andGetters() {
        User u = new User("mohid", "ADMIN");

        // If your class doesn't have these methods, remove this test
        u.setUsername("roma");
        u.setRole("WRITE");

        assertEquals("roma", u.getUsername());
        assertEquals("WRITE", u.getRole());
        assertEquals("roma", u.usernameProperty().get());
        assertEquals("WRITE", u.roleProperty().get());
    }
}
