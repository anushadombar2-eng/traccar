import { useCallback } from 'react';
import { useSelector } from 'react-redux';

export const useAdministrator = () =>
  useSelector((state) => {
    const admin = state.session.user.administrator;
    return admin;
  });

export const useManager = () =>
  useSelector((state) => {
    const admin = state.session.user.administrator;
    const manager = (state.session.user.userLimit || 0) !== 0;
    return admin || manager;
  });

export const useDeviceReadonly = () =>
  useSelector((state) => {
    const admin = state.session.user.administrator;
    const serverReadonly = state.session.server.readonly;
    const userReadonly = state.session.user.readonly;
    const serverDeviceReadonly = state.session.server.deviceReadonly;
    const userDeviceReadonly = state.session.user.deviceReadonly;
    return !admin && (serverReadonly || userReadonly || serverDeviceReadonly || userDeviceReadonly);
  });

export const useRestriction = (key) =>
  useSelector((state) => {
    const admin = state.session.user?.administrator;
    const serverValue = state.session.server?.[key];
    const userValue = state.session.user?.[key];
    return !admin && (serverValue || userValue);
  });

// Per-feature permissions set in the client dialog: the "permissions" user attribute holds
// "feature:flags" entries (v view, e edit, r remove). Features without an entry are allowed.
export const parsePermissions = (value) => {
  const result = {};
  (typeof value === 'string' ? value : '').split(',').forEach((entry) => {
    const index = entry.indexOf(':');
    if (index > 0) {
      result[entry.slice(0, index).trim()] = entry.slice(index + 1).trim();
    }
  });
  return result;
};

export const featureAllowed = (user, server, feature, action = 'v') => {
  if (!user || user.administrator) {
    return true;
  }
  const write = action === 'e' || action === 'r';
  if (write && !feature.startsWith('device.') && (user.readonly || server?.readonly)) {
    return false;
  }
  if (write && feature === 'devices' && (user.deviceReadonly || server?.deviceReadonly)) {
    return false;
  }
  if (feature === 'reports' && (user.disableReports || server?.disableReports)) {
    return false;
  }
  const flags = parsePermissions(user.attributes?.permissions)[feature];
  return flags == null || flags.includes(action);
};

export const usePermissionCheck = () => {
  const user = useSelector((state) => state.session.user);
  const server = useSelector((state) => state.session.server);
  return useCallback(
    (feature, action = 'v') => featureAllowed(user, server, feature, action),
    [user, server],
  );
};

export const useFeature = (feature, action = 'v') =>
  useSelector((state) => featureAllowed(state.session.user, state.session.server, feature, action));
