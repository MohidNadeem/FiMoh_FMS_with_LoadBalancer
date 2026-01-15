package fmsprojectmohid;

import javafx.beans.property.SimpleLongProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;

public class AuditLogRow {

    private final SimpleLongProperty id = new SimpleLongProperty();

    private final StringProperty localTs = new SimpleStringProperty();
    private final StringProperty remoteTs = new SimpleStringProperty();
    private final StringProperty level = new SimpleStringProperty();
    private final StringProperty actorUsername = new SimpleStringProperty();
    private final StringProperty eventType = new SimpleStringProperty();
    private final StringProperty entityType = new SimpleStringProperty();
    private final SimpleLongProperty entityId = new SimpleLongProperty();
    private final StringProperty details = new SimpleStringProperty();
    private final StringProperty metaJson = new SimpleStringProperty();

    private final StringProperty source = new SimpleStringProperty();

    public AuditLogRow(long id,
                       String localTs,
                       String remoteTs,
                       String level,
                       String actorUsername,
                       String eventType,
                       String entityType,
                       Long entityId,
                       String details,
                       String metaJson,
                       String source) {
        this.id.set(id);
        this.localTs.set(localTs == null ? "" : localTs);
        this.remoteTs.set(remoteTs == null ? "" : remoteTs);
        this.level.set(level == null ? "" : level);
        this.actorUsername.set(actorUsername == null ? "" : actorUsername);
        this.eventType.set(eventType == null ? "" : eventType);
        this.entityType.set(entityType == null ? "" : entityType);
        this.entityId.set(entityId == null ? -1L : entityId);
        this.details.set(details == null ? "" : details);
        this.metaJson.set(metaJson == null ? "" : metaJson);
        this.source.set(source == null ? "" : source);
    }

    public long getId() { return id.get(); }
    public String getLocalTs() { return localTs.get(); }
    public String getRemoteTs() { return remoteTs.get(); }
    public String getLevel() { return level.get(); }
    public String getActorUsername() { return actorUsername.get(); }
    public String getEventType() { return eventType.get(); }
    public String getEntityType() { return entityType.get(); }
    public long getEntityId() { return entityId.get(); }
    public String getDetails() { return details.get(); }
    public String getMetaJson() { return metaJson.get(); }
    public String getSource() { return source.get(); }

    public StringProperty localTsProperty() { return localTs; }
    public StringProperty remoteTsProperty() { return remoteTs; }
    public StringProperty levelProperty() { return level; }
    public StringProperty actorUsernameProperty() { return actorUsername; }
    public StringProperty eventTypeProperty() { return eventType; }
    public StringProperty entityTypeProperty() { return entityType; }
    public StringProperty detailsProperty() { return details; }
    public StringProperty metaJsonProperty() { return metaJson; }
    public StringProperty sourceProperty() { return source; }
}
