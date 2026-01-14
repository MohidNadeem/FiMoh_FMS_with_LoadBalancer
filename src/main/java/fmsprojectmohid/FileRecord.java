package fmsprojectmohid;

import javafx.beans.property.IntegerProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

/**
 * Represents a local cached file row (SQLite cached_files).
 * id       = local_id
 * remoteId = remote_id (nullable)
 */
public class FileRecord {

    private final IntegerProperty id = new SimpleIntegerProperty();

    private final StringProperty fileName   = new SimpleStringProperty("");
    private final StringProperty modifiedBy = new SimpleStringProperty("");
    private final StringProperty modifiedOn = new SimpleStringProperty("");
    private final StringProperty content    = new SimpleStringProperty("");

    private Integer remoteId;

    public FileRecord(int localId, String fileName, String modifiedBy, String modifiedOn, String content) {
        this.id.set(localId);
        this.fileName.set(fileName == null ? "" : fileName);
        this.modifiedBy.set(modifiedBy == null ? "" : modifiedBy);
        this.modifiedOn.set(modifiedOn == null ? "" : modifiedOn);
        this.content.set(content == null ? "" : content);
    }

    public int getId() { return id.get(); }
    public Integer getRemoteId() { return remoteId; }

    public String getFileName() { return fileName.get(); }
    public String getModifiedBy() { return modifiedBy.get(); }
    public String getModifiedOn() { return modifiedOn.get(); }
    public String getContent() { return content.get(); }

    public IntegerProperty idProperty() { return id; }
    public StringProperty fileNameProperty() { return fileName; }
    public StringProperty modifiedByProperty() { return modifiedBy; }
    public StringProperty modifiedOnProperty() { return modifiedOn; }
    public StringProperty contentProperty() { return content; }

    public void setRemoteId(Integer rid) { this.remoteId = rid; }
    public void setRemoteId(Long rid) { this.remoteId = (rid == null) ? null : rid.intValue(); }

    public void setFileName(String v) { fileName.set(v == null ? "" : v); }
    public void setModifiedBy(String v) { modifiedBy.set(v == null ? "" : v); }
    public void setModifiedOn(String v) { modifiedOn.set(v == null ? "" : v); }
    public void setContent(String v) { content.set(v == null ? "" : v); }
}
