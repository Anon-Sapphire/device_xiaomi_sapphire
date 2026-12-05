/*
 * SPDX-FileCopyrightText: 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * Sunlight mode backend.
 *
 * The framework drives the panel up to 2047. The panel can go up to 4095,
 * but only through the mi_disp HBM backlight feature. The Sunlight app picks
 * a level from the light sensor and publishes it in sys.sunlight.hbm
 * (0 = off). While a level is set, this daemon raises the panel whenever the
 * framework sits at its own maximum, and leaves it alone otherwise, so any
 * brightness change by the framework (slider, auto-brightness, dimming,
 * screen off) wins right away.
 */

#define LOG_TAG "sunlight-hbm"

#include <android-base/logging.h>
#include <android-base/properties.h>
#include <android-base/unique_fd.h>

#include <display/drm/mi_disp.h>

#include <fcntl.h>
#include <sys/ioctl.h>
#include <sys/system_properties.h>
#include <unistd.h>

#include <algorithm>
#include <chrono>
#include <cstring>
#include <string>

using android::base::unique_fd;

namespace {

constexpr const char* kLevelProp = "sys.sunlight.hbm";
constexpr const char* kDispFeature = "/dev/mi_display/disp_feature";

constexpr int kNormalMax = 2047;
constexpr int kHbmMax = 4095;
// How often to look at the panel while a level is set
constexpr auto kPollInterval = std::chrono::seconds(1);

int getBacklight(int fd) {
    disp_brightness_req req;
    memset(&req, 0, sizeof(req));
    req.base.disp_id = MI_DISP_PRIMARY;
    if (ioctl(fd, MI_DISP_IOCTL_GET_BRIGHTNESS, &req) < 0) {
        PLOG(ERROR) << "GET_BRIGHTNESS failed";
        return -1;
    }
    return static_cast<int>(req.brightness);
}

bool setHbmBacklight(int fd, int level) {
    disp_feature_req req;
    memset(&req, 0, sizeof(req));
    req.base.disp_id = MI_DISP_PRIMARY;
    req.feature_id = DISP_FEATURE_HBM_BACKLIGHT;
    req.feature_val = level;
    if (ioctl(fd, MI_DISP_IOCTL_SET_FEATURE, &req) < 0) {
        PLOG(ERROR) << "HBM backlight " << level << " failed";
        return false;
    }
    return true;
}

int readLevel() {
    int level = android::base::GetIntProperty(kLevelProp, 0);
    if (level <= kNormalMax) return 0;
    return std::min(level, kHbmMax);
}

}  // namespace

int main() {
    android::base::InitLogging(nullptr, android::base::LogdLogger(android::base::SYSTEM));

    unique_fd fd(open(kDispFeature, O_RDWR | O_CLOEXEC));
    if (fd.get() < 0) {
        PLOG(ERROR) << "Opening " << kDispFeature << " failed";
        return 1;
    }

    const prop_info* pi = nullptr;
    uint32_t serial = 0;

    while (true) {
        int level = readLevel();
        int current = getBacklight(fd.get());

        if (level > 0) {
            // At the framework maximum, or already boosted to a different level
            if (current == kNormalMax || (current > kNormalMax && current != level)) {
                if (setHbmBacklight(fd.get(), level)) {
                    LOG(INFO) << "Boost " << current << " -> " << level;
                }
            }
        } else if (current > kNormalMax) {
            // HBM is only entered from the framework maximum, go back there
            if (setHbmBacklight(fd.get(), kNormalMax)) {
                LOG(INFO) << "Boost off";
            }
        }

        if (pi == nullptr) pi = __system_property_find(kLevelProp);
        if (pi == nullptr) {
            // Not set yet, nothing to do until the app writes it
            sleep(1);
            continue;
        }

        if (level > 0) {
            // Keep checking: the framework may come back to its maximum
            timespec ts = {std::chrono::seconds(kPollInterval).count(), 0};
            __system_property_wait(pi, serial, &serial, &ts);
        } else {
            __system_property_wait(pi, serial, &serial, nullptr);
        }
    }
}
