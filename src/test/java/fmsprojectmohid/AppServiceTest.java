package fmsprojectmohid;

import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AppServiceTest {

    @Test
    void login_success_logsInfo_andTriggersSync() {
        LocalDB local = mock(LocalDB.class);
        RemoteDB remote = mock(RemoteDB.class);
        SyncService sync = mock(SyncService.class);
        AuditService audit = mock(AuditService.class);
        MqttGateway mqtt = mock(MqttGateway.class);

        when(local.validateUser("mohid", "123")).thenReturn(true);

        AppService svc = new AppService(local, remote, sync, audit, mqtt);

        boolean ok = svc.login("mohid", "123");
        assertTrue(ok);

        verify(audit).info(eq("mohid"), eq("LOGIN_SUCCESS"), eq("user"),
                isNull(), isNull(), contains("logged in"), isNull());
        verify(sync).syncNow("mohid");
        verify(audit, never()).warn(eq("mohid"), eq("LOGIN_FAILED"), any(), any(), any(), any(), any());
    }

    @Test
    void login_fail_logsWarn_andDoesNotSync() {
        LocalDB local = mock(LocalDB.class);
        RemoteDB remote = mock(RemoteDB.class);
        SyncService sync = mock(SyncService.class);
        AuditService audit = mock(AuditService.class);
        MqttGateway mqtt = mock(MqttGateway.class);

        when(local.validateUser("mohid", "bad")).thenReturn(false);

        AppService svc = new AppService(local, remote, sync, audit, mqtt);

        boolean ok = svc.login("mohid", "bad");
        assertFalse(ok);

        verify(audit).warn(eq("mohid"), eq("LOGIN_FAILED"), eq("user"),
                isNull(), isNull(), contains("Invalid"), isNull());
        verify(sync, never()).syncNow(anyString());
    }

    @Test
    void register_success_logsInfo_andSyncs() {
        LocalDB local = mock(LocalDB.class);
        RemoteDB remote = mock(RemoteDB.class);
        SyncService sync = mock(SyncService.class);
        AuditService audit = mock(AuditService.class);
        MqttGateway mqtt = mock(MqttGateway.class);

        when(local.addUser("ali", "pw", "standard")).thenReturn(true);

        AppService svc = new AppService(local, remote, sync, audit, mqtt);

        assertTrue(svc.register("ali", "pw", "standard"));

        verify(audit).info(eq("ali"), eq("REGISTER_SUCCESS"), eq("user"),
                isNull(), isNull(), contains("registered"), isNull());
        verify(sync).syncNow("ali");
    }

    @Test
    void updatePassword_wrongOldPassword_returnsFalse_andWarns() {
        LocalDB local = mock(LocalDB.class);
        RemoteDB remote = mock(RemoteDB.class);
        SyncService sync = mock(SyncService.class);
        AuditService audit = mock(AuditService.class);
        MqttGateway mqtt = mock(MqttGateway.class);

        when(local.validateUser("mohid", "oldWrong")).thenReturn(false);

        AppService svc = new AppService(local, remote, sync, audit, mqtt);

        assertFalse(svc.updatePassword("mohid", "oldWrong", "new"));

        verify(audit).warn(eq("mohid"), eq("PASSWORD_UPDATE_FAILED"), eq("user"),
                isNull(), isNull(), contains("Old password"), isNull());
        verify(local, never()).updatePassword(anyString(), anyString());
        verify(sync, never()).syncNow(anyString());
    }

    @Test
    void updatePassword_success_updatesLocal_logsInfo_andSyncs() {
        LocalDB local = mock(LocalDB.class);
        RemoteDB remote = mock(RemoteDB.class);
        SyncService sync = mock(SyncService.class);
        AuditService audit = mock(AuditService.class);
        MqttGateway mqtt = mock(MqttGateway.class);

        when(local.validateUser("mohid", "old")).thenReturn(true);
        when(local.updatePassword("mohid", "new")).thenReturn(true);

        AppService svc = new AppService(local, remote, sync, audit, mqtt);

        assertTrue(svc.updatePassword("mohid", "old", "new"));

        verify(local).updatePassword("mohid", "new");
        verify(audit).info(eq("mohid"), eq("PASSWORD_UPDATED"), eq("user"),
                isNull(), isNull(), contains("updated"), isNull());
        verify(sync).syncNow("mohid");
    }

    @Test
    void deleteAccount_wrongPassword_returnsFalse_andWarns() {
        LocalDB local = mock(LocalDB.class);
        RemoteDB remote = mock(RemoteDB.class);
        SyncService sync = mock(SyncService.class);
        AuditService audit = mock(AuditService.class);
        MqttGateway mqtt = mock(MqttGateway.class);

        when(local.validateUser("mohid", "bad")).thenReturn(false);

        AppService svc = new AppService(local, remote, sync, audit, mqtt);

        assertFalse(svc.deleteAccount("mohid", "bad"));

        verify(audit).warn(eq("mohid"), eq("ACCOUNT_DELETE_FAILED"), eq("user"),
                isNull(), isNull(), contains("Password incorrect"), isNull());
        verify(local, never()).deleteUser(anyString());
        verify(sync, never()).syncNow(anyString());
    }

    @Test
    void deleteAccount_success_deletes_logsInfo_andSyncs() {
        LocalDB local = mock(LocalDB.class);
        RemoteDB remote = mock(RemoteDB.class);
        SyncService sync = mock(SyncService.class);
        AuditService audit = mock(AuditService.class);
        MqttGateway mqtt = mock(MqttGateway.class);

        when(local.validateUser("mohid", "pw")).thenReturn(true);
        when(local.deleteUser("mohid")).thenReturn(true);

        AppService svc = new AppService(local, remote, sync, audit, mqtt);

        assertTrue(svc.deleteAccount("mohid", "pw"));

        verify(local).deleteUser("mohid");
        verify(audit).info(eq("mohid"), eq("ACCOUNT_DELETED"), eq("user"),
                isNull(), isNull(), contains("deleted"), isNull());
        verify(sync).syncNow("mohid");
    }

    @Test
    void getFiles_delegatesToLocalDb() {
        LocalDB local = mock(LocalDB.class);
        RemoteDB remote = mock(RemoteDB.class);
        SyncService sync = mock(SyncService.class);
        AuditService audit = mock(AuditService.class);
        MqttGateway mqtt = mock(MqttGateway.class);

        ObservableList<FileRecord> list = FXCollections.observableArrayList();
        when(local.getMyFiles("mohid")).thenReturn(list);

        AppService svc = new AppService(local, remote, sync, audit, mqtt);

        assertSame(list, svc.getFiles("mohid"));
        verify(local).getMyFiles("mohid");
    }
}
