package rikka.shizuku;

import android.content.ComponentName;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;
import android.util.Log;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import moe.shizuku.server.IShizukuServiceConnection;

class ShizukuServiceConnection extends IShizukuServiceConnection.Stub {

    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private final Set<ServiceConnection> connections = new HashSet<>();
    private final ComponentName componentName;
    private final IBinder.DeathRecipient deathRecipient = this::died;
    private IBinder binder;

    public ShizukuServiceConnection(Shizuku.UserServiceArgs args) {
        this.componentName = args.componentName;
    }

    private boolean dead = false;

    public synchronized void addConnection(@Nullable ServiceConnection conn) {
        if (conn != null) {
            connections.add(conn);
        }
    }

    public synchronized void removeConnection(@Nullable ServiceConnection conn) {
        if (conn != null) {
            connections.remove(conn);
        }
    }

    public synchronized void clearConnections() {
        dead = true;
        if (binder != null) {
            binder.unlinkToDeath(deathRecipient, 0);
            binder = null;
        }
        connections.clear();
    }

    @Override
    public synchronized void connected(IBinder binder) {
        if (dead) return;

        if (this.binder != binder) {
            if (this.binder != null) {
                this.binder.unlinkToDeath(deathRecipient, 0);
                this.binder = null;
            }
            try {
                binder.linkToDeath(deathRecipient, 0);
            } catch (RemoteException e) {
                Log.w("ShizukuServiceConnection", "linkToDeath", e);
                died();
                return;
            }
            // Keep the Binder alive so its death notification remains registered.
            this.binder = binder;
        }

        MAIN_HANDLER.post(() -> {
                    List<ServiceConnection> snapshot;
                    synchronized (this) {
                        if (dead) return;
                        snapshot = new ArrayList<>(connections);
                    }
                    for (ServiceConnection conn : snapshot) {
                        conn.onServiceConnected(componentName, binder);
                    }
                }
        );
    }

    @Override
    public synchronized void died() {
        if (dead) return;
        dead = true;
        if (binder != null) {
            binder.unlinkToDeath(deathRecipient, 0);
            binder = null;
        }
        ShizukuServiceConnections.remove(this);

        MAIN_HANDLER.post(() -> {
                    List<ServiceConnection> snapshot;
                    synchronized (this) {
                        snapshot = new ArrayList<>(connections);
                        connections.clear();
                    }
                    for (ServiceConnection conn : snapshot) {
                        conn.onServiceDisconnected(componentName);
                    }
                }
        );
    }
}
