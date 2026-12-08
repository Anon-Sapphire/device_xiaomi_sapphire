/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * Touch game mode backend.
 *
 * The FocalTech driver only writes its tuning registers (active scan,
 * up threshold, tolerance, edge filter, panel orientation) to the IC while
 * its game mode is on, and the IC forgets them every time the panel
 * suspends. MIUI's Game Turbo drives this through /dev/xiaomi-touch; nothing
 * does here.
 *
 * SapphireTouchGame publishes the state in sys.touchgame.state as
 * "<game> <rotation> <seq>":
 *   game      1 while a game is in the foreground, 0 otherwise
 *   rotation  display rotation, 0..3 (0, 90, 180, 270 degrees)
 *   seq       bumped to ask for a full re-apply (after every screen on)
 *
 * Game on applies everything, a rotation change in game only moves the edge
 * filter, game off puts the driver defaults back and then leaves game mode.
 */

#define LOG_TAG "touch-game"

#include <android-base/logging.h>
#include <android-base/properties.h>
#include <android-base/unique_fd.h>

#include <fcntl.h>
#include <sys/ioctl.h>
#include <sys/system_properties.h>
#include <unistd.h>

#include <cstdio>
#include <cstring>
#include <string>

using android::base::unique_fd;

namespace {

constexpr const char* kStateProp = "sys.touchgame.state";
constexpr const char* kTouchDev = "/dev/xiaomi-touch";

// Same layout as the UDFPS handler: SET_CUR_VALUE, the driver copies
// kBufSize ints in and out ([0] display id, [1] mode, [2] value)
constexpr int kTouchMagic = 'T';
constexpr int kSetCurValue = 0;
constexpr int kBufSize = 256;

enum TouchMode {
    kGameMode = 0,
    kActiveMode = 1,
    kUpThreshold = 2,
    kTolerance = 3,
    kEdgeFilter = 7,
    kPanelOrientation = 8,
};

// Driver defaults (also what the game profile uses, except active mode and
// the orientation, which follows the display)
constexpr int kDefaultUpThreshold = 2;
constexpr int kDefaultTolerance = 2;
constexpr int kDefaultEdgeFilter = 2;

struct State {
    int game = 0;
    int rotation = 0;
    int seq = -1;
};

bool setMode(int fd, int mode, int value) {
    int buf[kBufSize];
    memset(buf, 0, sizeof(buf));
    buf[1] = mode;
    buf[2] = value;
    if (ioctl(fd, _IO(kTouchMagic, kSetCurValue), buf) < 0) {
        PLOG(ERROR) << "Touch mode " << mode << " = " << value << " failed";
        return false;
    }
    return true;
}

bool applyGame(int fd, int rotation) {
    bool ok = true;
    // Game mode first: the driver drops the other writes while it is off
    ok &= setMode(fd, kGameMode, 1);
    ok &= setMode(fd, kActiveMode, 1);
    ok &= setMode(fd, kUpThreshold, kDefaultUpThreshold);
    ok &= setMode(fd, kTolerance, kDefaultTolerance);
    ok &= setMode(fd, kEdgeFilter, kDefaultEdgeFilter);
    ok &= setMode(fd, kPanelOrientation, rotation);
    LOG(INFO) << "Game mode on, rotation " << rotation << (ok ? "" : " (with errors)");
    return ok;
}

bool restoreDefaults(int fd) {
    bool ok = true;
    // Defaults back while game mode still lets the writes through, then off
    ok &= setMode(fd, kPanelOrientation, 0);
    ok &= setMode(fd, kEdgeFilter, kDefaultEdgeFilter);
    ok &= setMode(fd, kTolerance, kDefaultTolerance);
    ok &= setMode(fd, kUpThreshold, kDefaultUpThreshold);
    ok &= setMode(fd, kActiveMode, 0);
    ok &= setMode(fd, kGameMode, 0);
    LOG(INFO) << "Game mode off" << (ok ? "" : " (with errors)");
    return ok;
}

bool parseState(const std::string& value, State* state) {
    State s;
    if (sscanf(value.c_str(), "%d %d %d", &s.game, &s.rotation, &s.seq) != 3) return false;
    if (s.game != 0 && s.game != 1) return false;
    if (s.rotation < 0 || s.rotation > 3) return false;
    *state = s;
    return true;
}

}  // namespace

int main() {
    android::base::InitLogging(nullptr, android::base::LogdLogger(android::base::SYSTEM));

    const prop_info* pi;
    while ((pi = __system_property_find(kStateProp)) == nullptr) {
        android::base::WaitForPropertyCreation(kStateProp);
    }

    State applied;
    uint32_t serial = 0;
    while (true) {
        __system_property_wait(pi, serial, &serial, nullptr);

        State next;
        std::string value = android::base::GetProperty(kStateProp, "");
        if (!parseState(value, &next)) {
            LOG(WARNING) << "Ignoring " << kStateProp << "=" << value;
            continue;
        }

        unique_fd fd(open(kTouchDev, O_RDWR | O_CLOEXEC));
        if (fd < 0) {
            PLOG(ERROR) << "Failed to open " << kTouchDev;
            continue;
        }

        if (next.game) {
            if (!applied.game || next.seq != applied.seq) {
                applyGame(fd.get(), next.rotation);
            } else if (next.rotation != applied.rotation) {
                setMode(fd.get(), kPanelOrientation, next.rotation);
                LOG(INFO) << "Rotation " << next.rotation;
            }
        } else if (applied.game) {
            restoreDefaults(fd.get());
        }
        applied = next;
    }
    return 0;
}
