/* Native candidate transport; separate explicit identity approval remains required. */
#include <bluetooth/bluetooth.h>
#include <bluetooth/rfcomm.h>
#include <bluetooth/sdp.h>
#include <bluetooth/sdp_lib.h>
#include <gio/gio.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <unistd.h>
#include <sys/socket.h>
#include <errno.h>
#include <fcntl.h>
#include <poll.h>

static const uint8_t service_uuid[16] = {
    0x9f, 0x6b, 0x53, 0xce, 0x22, 0xbf, 0x4c, 0xf9,
    0x9c, 0x3f, 0x7a, 0x2f, 0xb4, 0xc8, 0x45, 0xe1
};

/* Fail closed: an unavailable system bus or absent/changed bond is denial. */
static bool bonded_on_adapter(GDBusConnection *bus, const char *local,
                              const char *remote) {
    GError *error = NULL;
    GVariant *reply = g_dbus_connection_call_sync(
        bus, "org.bluez", "/", "org.freedesktop.DBus.ObjectManager",
        "GetManagedObjects", NULL, G_VARIANT_TYPE("(a{oa{sa{sv}}})"),
        G_DBUS_CALL_FLAGS_NONE, 3000, NULL, &error);
    if (!reply) {
        g_clear_error(&error);
        return false;
    }
    GVariant *objects = g_variant_get_child_value(reply, 0);
    GVariantIter iter;
    const char *path;
    GVariant *interfaces;
    char *adapter_path = NULL;
    g_variant_iter_init(&iter, objects);
    while (g_variant_iter_next(&iter, "{&o@a{sa{sv}}}", &path, &interfaces)) {
        GVariant *props = g_variant_lookup_value(interfaces, "org.bluez.Adapter1",
                                                 G_VARIANT_TYPE("a{sv}"));
        if (props) {
            const char *addr = NULL;
            gboolean powered = FALSE;
            if (g_variant_lookup(props, "Address", "&s", &addr) &&
                g_variant_lookup(props, "Powered", "b", &powered) &&
                powered && g_ascii_strcasecmp(addr, local) == 0) {
                g_free(adapter_path);
                adapter_path = g_strdup(path);
            }
            g_variant_unref(props);
        }
        g_variant_unref(interfaces);
    }
    bool found = false;
    if (adapter_path) {
        g_variant_iter_init(&iter, objects);
        while (g_variant_iter_next(&iter, "{&o@a{sa{sv}}}", &path, &interfaces)) {
            GVariant *props = g_variant_lookup_value(interfaces, "org.bluez.Device1",
                                                     G_VARIANT_TYPE("a{sv}"));
            if (props) {
                const char *addr = NULL, *adapter = NULL;
                gboolean paired = FALSE, bonded = FALSE;
                /* Bonded may be absent on older BlueZ. Do not silently treat
                 * Trusted as authentication. Report unsupported evidence. */
                if (g_variant_lookup(props, "Address", "&s", &addr) &&
                    g_variant_lookup(props, "Adapter", "&o", &adapter) &&
                    g_variant_lookup(props, "Paired", "b", &paired) &&
                    g_variant_lookup(props, "Bonded", "b", &bonded) &&
                    paired && bonded && g_str_equal(adapter, adapter_path) &&
                    g_ascii_strcasecmp(addr, remote) == 0) {
                    found = true;
                }
                g_variant_unref(props);
            }
            g_variant_unref(interfaces);
        }
    }
    g_free(adapter_path);
    g_variant_unref(objects);
    g_variant_unref(reply);
    return found;
}

/* Use SDP, not a guessed channel or standard Bluetooth audio profile. */
static int resolve_channel(const bdaddr_t *local, const bdaddr_t *remote) {
    sdp_session_t *session = sdp_connect(local, remote, 0);
    if (!session) return -1;
    uuid_t uuid;
    sdp_uuid128_create(&uuid, service_uuid);
    uint32_t range = 0x0000ffff;
    sdp_list_t *search = sdp_list_append(NULL, &uuid);
    sdp_list_t *attrs = sdp_list_append(NULL, &range);
    sdp_list_t *responses = NULL;
    int selected = -1;
    unsigned matches = 0;
    int rc = sdp_service_search_attr_req(session, search, SDP_ATTR_REQ_RANGE,
                                         attrs, &responses);
    if (rc == 0) {
        for (sdp_list_t *item = responses; item; item = item->next) {
            sdp_record_t *record = item->data;
            sdp_list_t *protocols = NULL;
            if (sdp_get_access_protos(record, &protocols) == 0) {
                int channel = sdp_get_proto_port(protocols, RFCOMM_UUID);
                if (channel >= 1 && channel <= 30) {
                    selected = channel;
                    ++matches;
                }
            }
            for (sdp_list_t *p = protocols; p; p = p->next)
                sdp_list_free(p->data, NULL);
            sdp_list_free(protocols, NULL);
        }
    }
    for (sdp_list_t *item = responses; item; item = item->next)
        sdp_record_free(item->data);
    sdp_list_free(responses, NULL);
    sdp_list_free(search, NULL);
    sdp_list_free(attrs, NULL);
    sdp_close(session);
    return matches == 1 ? selected : -1;
}

static bool valid_address(const char *text) {
    if (strlen(text) != 17) return false;
    for (size_t i = 0; i < 17; ++i) {
        if (i % 3 == 2 ? text[i] != ':' : !g_ascii_isxdigit(text[i]))
            return false;
    }
    return true;
}

static int connect_secure(const bdaddr_t *local, const bdaddr_t *remote,
                          int channel) {
    int fd = socket(AF_BLUETOOTH, SOCK_STREAM | SOCK_CLOEXEC | SOCK_NONBLOCK, BTPROTO_RFCOMM);
    if (fd < 0) return -1;
    struct bt_security security = { .level = BT_SECURITY_HIGH };
    struct sockaddr_rc src = { .rc_family = AF_BLUETOOTH };
    struct sockaddr_rc dst = {
        .rc_family = AF_BLUETOOTH, .rc_channel = (uint8_t)channel
    };
    bacpy(&src.rc_bdaddr, local);
    bacpy(&dst.rc_bdaddr, remote);
    if (setsockopt(fd, SOL_BLUETOOTH, BT_SECURITY, &security, sizeof(security)) < 0 ||
        bind(fd, (struct sockaddr *)&src, sizeof(src)) < 0) {
        close(fd);
        return -1;
    }
    if (connect(fd, (struct sockaddr *)&dst, sizeof(dst)) < 0) {
        if (errno != EINPROGRESS && errno != EAGAIN) {
            close(fd);
            return -1;
        }
        struct pollfd p = { .fd = fd, .events = POLLOUT };
        int ready = poll(&p, 1, 5000);
        int err = 0;
        socklen_t err_len = sizeof(err);
        if (ready <= 0 || !(p.revents & POLLOUT) ||
            getsockopt(fd, SOL_SOCKET, SO_ERROR, &err, &err_len) < 0 || err != 0) {
            close(fd);
            return -1;
        }
    }
    memset(&security, 0, sizeof(security));
    socklen_t length = sizeof(security);
    if (getsockopt(fd, SOL_BLUETOOTH, BT_SECURITY, &security, &length) < 0 ||
        length != sizeof(security) || security.level < BT_SECURITY_HIGH) {
        close(fd);
        return -1;
    }
    return fd;
}


/* Returns an owned nonblocking socket or a negative diagnostic code.
 * SDP is blocking in libbluetooth; run this only on a worker thread.
 * This does NOT authorize the phone or assert first-use identity proof. */
int wl_rfcomm_candidate(const char *local_text, const char *remote_text) {
    if (!local_text || !remote_text || !valid_address(local_text) ||
        !valid_address(remote_text)) return -2;
    GDBusConnection *bus = g_bus_get_sync(G_BUS_TYPE_SYSTEM, NULL, NULL);
    if (!bus || !bonded_on_adapter(bus, local_text, remote_text)) {
        if (bus) g_object_unref(bus);
        return -3;
    }
    bdaddr_t local, remote;
    str2ba(local_text, &local);
    str2ba(remote_text, &remote);
    int channel = resolve_channel(&local, &remote);
    if (channel < 0) { g_object_unref(bus); return -4; }
    int fd = connect_secure(&local, &remote, channel);
    if (fd < 0 || !bonded_on_adapter(bus, local_text, remote_text)) {
        if (fd >= 0) close(fd);
        g_object_unref(bus);
        return -5;
    }
    g_object_unref(bus);
    return fd;
}

typedef void (*wl_device_cb)(void *, const char *, const char *, const char *, bool, bool);

/* Report BlueZ device identity and bond properties from one ObjectManager
 * snapshot. Strings are borrowed for the callback duration only. */
int wl_devices(wl_device_cb cb, void *user) {
    if (!cb) return -2;
    GDBusConnection *bus = g_bus_get_sync(G_BUS_TYPE_SYSTEM, NULL, NULL);
    if (!bus) return -3;
    GError *error = NULL;
    GVariant *reply = g_dbus_connection_call_sync(bus, "org.bluez", "/",
        "org.freedesktop.DBus.ObjectManager", "GetManagedObjects", NULL,
        G_VARIANT_TYPE("(a{oa{sa{sv}}})"), G_DBUS_CALL_FLAGS_NONE, 3000, NULL, &error);
    g_object_unref(bus);
    if (!reply) { g_clear_error(&error); return -3; }
    GVariant *objects = g_variant_get_child_value(reply, 0);
    GVariantIter iter;
    const char *path;
    GVariant *interfaces;
    g_variant_iter_init(&iter, objects);
    unsigned count = 0;
    while (g_variant_iter_next(&iter, "{&o@a{sa{sv}}}", &path, &interfaces)) {
        GVariant *props = g_variant_lookup_value(interfaces, "org.bluez.Device1", G_VARIANT_TYPE("a{sv}"));
        if (props) {
            const char *address = NULL, *adapter = NULL, *alias = "";
            gboolean paired = FALSE, bonded = FALSE;
            if (g_variant_lookup(props, "Address", "&s", &address) &&
                g_variant_lookup(props, "Adapter", "&o", &adapter) &&
                valid_address(address) && count < 128) {
                g_variant_lookup(props, "Alias", "&s", &alias);
                g_variant_lookup(props, "Paired", "b", &paired);
                g_variant_lookup(props, "Bonded", "b", &bonded);
                cb(user, address, adapter, alias, paired != FALSE, bonded != FALSE);
                ++count;
            }
            g_variant_unref(props);
        }
        g_variant_unref(interfaces);
    }
    g_variant_unref(objects);
    g_variant_unref(reply);
    return (int)count;
}

/* Resolve requested adapter/device against fresh BlueZ properties. Never
 * pass an arbitrary user-supplied object path to D-Bus. */
static GVariant *objects(GDBusConnection *bus) {
    GVariant *reply = g_dbus_connection_call_sync(bus, "org.bluez", "/",
        "org.freedesktop.DBus.ObjectManager", "GetManagedObjects", NULL,
        G_VARIANT_TYPE("(a{oa{sa{sv}}})"), G_DBUS_CALL_FLAGS_NONE, 3000, NULL, NULL);
    if (!reply) return NULL;
    GVariant *result = g_variant_get_child_value(reply, 0);
    g_variant_unref(reply);
    return result;
}

static char *find_path(GVariant *all, const char *interface, const char *address,
                       const char *adapter) {
    GVariantIter iter;
    const char *path;
    GVariant *interfaces;
    char *result = NULL;
    g_variant_iter_init(&iter, all);
    while (g_variant_iter_next(&iter, "{&o@a{sa{sv}}}", &path, &interfaces)) {
        GVariant *p = g_variant_lookup_value(interfaces, interface, G_VARIANT_TYPE("a{sv}"));
        if (p) {
            const char *a = NULL, *parent = NULL;
            gboolean powered = FALSE;
            if (g_variant_lookup(p, "Address", "&s", &a) &&
                g_ascii_strcasecmp(a, address) == 0 &&
                (adapter ? (g_variant_lookup(p, "Adapter", "&o", &parent) &&
                            g_str_equal(parent, adapter)) :
                           (g_variant_lookup(p, "Powered", "b", &powered) && powered))) {
                g_free(result);
                result = g_strdup(path);
            }
            g_variant_unref(p);
        }
        g_variant_unref(interfaces);
    }
    return result;
}

typedef void (*wl_adapter_cb)(void *, const char *, const char *, bool);

int wl_adapters(wl_adapter_cb cb, void *user) {
    if (!cb) return -2;
    GDBusConnection *bus = g_bus_get_sync(G_BUS_TYPE_SYSTEM, NULL, NULL);
    if (!bus) return -3;
    GVariant *all = objects(bus);
    g_object_unref(bus);
    if (!all) return -3;
    GVariantIter iter;
    const char *path;
    GVariant *interfaces;
    unsigned count = 0;
    g_variant_iter_init(&iter, all);
    while (g_variant_iter_next(&iter, "{&o@a{sa{sv}}}", &path, &interfaces)) {
        GVariant *p = g_variant_lookup_value(interfaces, "org.bluez.Adapter1", G_VARIANT_TYPE("a{sv}"));
        if (p) {
            const char *addr = NULL;
            gboolean powered = FALSE;
            if (count < 16 && g_variant_lookup(p, "Address", "&s", &addr) &&
                valid_address(addr) && g_variant_lookup(p, "Powered", "b", &powered)) {
                cb(user, addr, path, powered != FALSE);
                ++count;
            }
            g_variant_unref(p);
        }
        g_variant_unref(interfaces);
    }
    g_variant_unref(all);
    return (int)count;
}

/* Bounded discovery lease on our own D-Bus connection. Stop only our
 * discovery session; BlueZ shares discovery between callers. */
int wl_scan(const char *local, unsigned duration_ms) {
    if (!local || !valid_address(local) || duration_ms == 0 || duration_ms > 10000) return -2;
    GDBusConnection *bus = g_bus_get_sync(G_BUS_TYPE_SYSTEM, NULL, NULL);
    if (!bus) return -3;
    GVariant *all = objects(bus);
    char *adapter = all ? find_path(all, "org.bluez.Adapter1", local, NULL) : NULL;
    if (all) g_variant_unref(all);
    if (!adapter) { g_object_unref(bus); return -3; }
    GVariantBuilder filter;
    g_variant_builder_init(&filter, G_VARIANT_TYPE("a{sv}"));
    g_variant_builder_add(&filter, "{sv}", "Transport", g_variant_new_string("bredr"));
    GVariant *reply = g_dbus_connection_call_sync(bus, "org.bluez", adapter,
        "org.bluez.Adapter1", "SetDiscoveryFilter",
        g_variant_new("(a{sv})", &filter), NULL, G_DBUS_CALL_FLAGS_NONE, 3000, NULL, NULL);
    int rc = -4;
    if (reply) {
        g_variant_unref(reply);
        reply = g_dbus_connection_call_sync(bus, "org.bluez", adapter,
            "org.bluez.Adapter1", "StartDiscovery", NULL, NULL,
            G_DBUS_CALL_FLAGS_NONE, 3000, NULL, NULL);
        if (reply) {
            g_variant_unref(reply);
            g_usleep((gulong)duration_ms * 1000);
            reply = g_dbus_connection_call_sync(bus, "org.bluez", adapter,
                "org.bluez.Adapter1", "StopDiscovery", NULL, NULL,
                G_DBUS_CALL_FLAGS_NONE, 3000, NULL, NULL);
            if (reply) { g_variant_unref(reply); rc = 0; }
        }
    }
    /* Reset only our discovery filter. */
    g_variant_builder_init(&filter, G_VARIANT_TYPE("a{sv}"));
    reply = g_dbus_connection_call_sync(bus, "org.bluez", adapter,
        "org.bluez.Adapter1", "SetDiscoveryFilter",
        g_variant_new("(a{sv})", &filter), NULL, G_DBUS_CALL_FLAGS_NONE, 3000, NULL, NULL);
    if (reply) g_variant_unref(reply);
    g_free(adapter);
    g_object_unref(bus);
    return rc;
}

/* Pair via the OS's existing agent. No custom agent accepts passkeys or
 * Just Works on behalf of the user. Never set Trusted automatically. */
int wl_pair(const char *local, const char *remote) {
    if (!local || !remote || !valid_address(local) || !valid_address(remote)) return -2;
    GDBusConnection *bus = g_bus_get_sync(G_BUS_TYPE_SYSTEM, NULL, NULL);
    if (!bus) return -3;
    GVariant *all = objects(bus);
    char *adapter = all ? find_path(all, "org.bluez.Adapter1", local, NULL) : NULL;
    char *device = adapter ? find_path(all, "org.bluez.Device1", remote, adapter) : NULL;
    if (all) g_variant_unref(all);
    if (!device) { g_free(adapter); g_object_unref(bus); return -3; }
    GVariant *reply = g_dbus_connection_call_sync(bus, "org.bluez", device,
        "org.bluez.Device1", "Pair", NULL, NULL,
        G_DBUS_CALL_FLAGS_NONE, 60000, NULL, NULL);
    int rc = -4;
    if (reply) {
        g_variant_unref(reply);
        rc = bonded_on_adapter(bus, local, remote) ? 0 : -5;
    }
    g_free(device);
    g_free(adapter);
    g_object_unref(bus);
    return rc;
}
