package fmsprojectmohid;

import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

public class SharedFileRecord {

    private final int remoteFileId;
    private final StringProperty fileName = new SimpleStringProperty();
    private final StringProperty owner = new SimpleStringProperty();
    private final StringProperty permission = new SimpleStringProperty();
    private final StringProperty updatedAt = new SimpleStringProperty();

    public SharedFileRecord(int remoteFileId, String fileName, String owner, String permission, String updatedAt) {
        this.remoteFileId = remoteFileId;
        this.fileName.set(fileName);
        this.owner.set(owner);
        this.permission.set(permission);
        this.updatedAt.set(updatedAt);
    }

    public int getRemoteFileId() { return remoteFileId; }
    public String getFileName() { return fileName.get(); }
    public String getOwner() { return owner.get(); }
    public String getPermission() { return permission.get(); }
    public String getUpdatedAt() { return updatedAt.get(); }

    public StringProperty fileNameProperty() { return fileName; }
    public StringProperty ownerProperty() { return owner; }
    public StringProperty permissionProperty() { return permission; }
    public StringProperty updatedAtProperty() { return updatedAt; }
}
