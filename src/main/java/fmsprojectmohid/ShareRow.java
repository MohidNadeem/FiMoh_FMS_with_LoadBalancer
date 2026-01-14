package fmsprojectmohid;

import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

public class ShareRow {
    private final long userId;
    private final StringProperty username = new SimpleStringProperty();
    private final StringProperty permission = new SimpleStringProperty();
    private final StringProperty createdAt = new SimpleStringProperty();

    public ShareRow(long userId, String username, String permission, String createdAt) {
        this.userId = userId;
        this.username.set(username);
        this.permission.set(permission);
        this.createdAt.set(createdAt);
    }

    public long getUserId() { return userId; }
    public String getUsername() { return username.get(); }
    public String getPermission() { return permission.get(); }
    public String getCreatedAt() { return createdAt.get(); }

    public StringProperty usernameProperty() { return username; }
    public StringProperty permissionProperty() { return permission; }
    public StringProperty createdAtProperty() { return createdAt; }
}
