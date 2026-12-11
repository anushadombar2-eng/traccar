/*
 * Copyright 2026 Anton Tananaev (anton@traccar.org)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.traccar.api.gpswox;

import org.traccar.model.Device;
import org.traccar.model.Driver;
import org.traccar.storage.StorageException;
import org.traccar.storage.query.Columns;
import org.traccar.storage.query.Condition;
import org.traccar.storage.query.Request;

import jakarta.inject.Singleton;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Drivers. The RFID of a driver is the Traccar driver identifier reported by the devices.
 */
@Singleton
public class DriverApi extends GpswoxModule {

    private static final SecureRandom RANDOM = new SecureRandom();

    @Override
    public void register(GpswoxRouter router) {
        router.add("GET", "get_user_drivers", this::getDrivers);
        router.add("GET", "add_user_driver_data", request -> formData(request, null));
        router.add("POST", "add_user_driver", request -> saveDriver(request, null));
        router.add("GET", "edit_user_driver_data", request -> formData(request, requestDriver(request)));
        router.add("POST,PUT", "edit_user_driver", request -> saveDriver(request, requestDriver(request)));
        router.add("GET,POST,DELETE", "destroy_user_driver", this::destroyDriver);
    }

    public static Map<String, Object> driverItem(Driver driver, GpswoxFormat format) {
        return map(
                "id", driver.getId(),
                "user_id", null,
                "device_id", driver.hasAttribute("deviceId") ? driver.getLong("deviceId") : null,
                "device_port", null,
                "name", driver.getName(),
                "rfid", driver.getUniqueId(),
                "phone", driver.getString("phone", ""),
                "email", driver.getString("email", ""),
                "description", driver.getString("description", ""),
                "created_at", null,
                "updated_at", null);
    }

    private Map<String, Object> item(GpswoxRequest request, Driver driver) throws StorageException {
        Map<String, Object> item = driverItem(driver, format(request));
        item.put("user_id", request.getUserId());
        item.put("devices", ownerIds(Device.class, Driver.class, driver.getId()));
        return item;
    }

    private Driver requestDriver(GpswoxRequest request) throws StorageException {
        GpswoxParams params = request.getParams();
        Long id = params.getLong("user_driver_id");
        if (id == null) {
            id = params.getLong("id");
        }
        return requireObject(request, Driver.class, id, "user_driver_id");
    }

    private Object getDrivers(GpswoxRequest request) throws Exception {
        List<Map<String, Object>> items = new ArrayList<>();
        for (Driver driver : userObjects(request.getUserId(), Driver.class)) {
            items.add(item(request, driver));
        }
        return ok("items", map("drivers", paginated(items, request.getParams(), 50, "/api/get_user_drivers")));
    }

    private Object formData(GpswoxRequest request, Driver driver) throws Exception {
        List<Map<String, Object>> devices = new ArrayList<>();
        for (Device device : devices(request)) {
            devices.add(map(
                    "id", device.getId(),
                    "user_id", null,
                    "traccar_device_id", device.getId(),
                    "icon_id", DeviceApi.iconId(device),
                    "active", device.getDisabled() ? 0 : 1,
                    "deleted", 0,
                    "name", device.getName(),
                    "imei", device.getUniqueId(),
                    "value", device.getName(),
                    "title", device.getName()));
        }
        Map<String, Object> result = map();
        if (driver != null) {
            result.put("item", item(request, driver));
        }
        result.put("devices", devices);
        result.put("status", 1);
        return result;
    }

    private Object saveDriver(GpswoxRequest request, Driver existing) throws Exception {
        GpswoxParams params = request.getParams();
        Driver driver = existing != null ? existing : new Driver();
        String name = params.getString("name");
        if (name != null && !name.isEmpty()) {
            driver.setName(name);
        } else if (existing == null) {
            throw GpswoxException.required("name");
        }
        String rfid = params.getString("rfid");
        if (rfid != null && !rfid.isEmpty()) {
            driver.setUniqueId(rfid);
        } else if (existing == null) {
            byte[] random = new byte[6];
            RANDOM.nextBytes(random);
            driver.setUniqueId("driver-" + HexFormat.of().formatHex(random));
        }
        Driver duplicate = storage.getObject(Driver.class, new Request(
                new Columns.Include("id"), new Condition.Equals("uniqueId", driver.getUniqueId())));
        if (duplicate != null && duplicate.getId() != driver.getId()) {
            throw GpswoxException.validation("rfid", "The rfid has already been taken.");
        }
        for (String field : List.of("phone", "email", "description")) {
            if (params.contains(field)) {
                String value = params.getString(field);
                if (value == null || value.isEmpty()) {
                    driver.getAttributes().remove(field);
                } else {
                    driver.getAttributes().put(field, value);
                }
            }
        }
        long deviceId = params.getLong("device_id", 0);
        if (params.contains("device_id")) {
            if (deviceId > 0) {
                requireObject(request, Device.class, deviceId, "device_id");
                driver.getAttributes().put("deviceId", deviceId);
            } else {
                driver.getAttributes().remove("deviceId");
            }
        }
        if (existing == null) {
            create(request, driver);
        } else {
            update(request, driver);
        }
        if (params.contains("selected_devices") || params.contains("device_id")) {
            Set<Long> devices = new LinkedHashSet<>(params.getIds("selected_devices"));
            if (deviceId > 0) {
                devices.add(deviceId);
            }
            for (long id : devices) {
                requireObject(request, Device.class, id, "selected_devices");
            }
            syncOwners(request, Device.class, devices, Driver.class, driver.getId());
        }
        return ok("item", item(request, driver));
    }

    private Object destroyDriver(GpswoxRequest request) throws Exception {
        Driver driver = requestDriver(request);
        remove(request, Driver.class, driver.getId());
        return ok();
    }

}
