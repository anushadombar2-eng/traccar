// Object icon settings shared by the object dialog and the map markers.

export const iconColors = {
  green: { label: 'Green', value: '#2e9e44' },
  yellow: { label: 'Yellow', value: '#f2b705' },
  red: { label: 'Red', value: '#e53935' },
  blue: { label: 'Blue', value: '#1e88e5' },
  orange: { label: 'Orange', value: '#fb8c00' },
  black: { label: 'Black', value: '#263238' },
};

export const iconTypes = [
  { id: 'arrow', label: 'Arrow' },
  { id: 'rotating', label: 'Rotating icon' },
  { id: 'icon', label: 'Icon' },
];

export const motionStates = [
  { id: 'moving', label: 'Moving', attribute: 'iconColorMoving', defaultColor: 'green' },
  { id: 'stopped', label: 'Stopped', attribute: 'iconColorStopped', defaultColor: 'yellow' },
  { id: 'offline', label: 'Offline', attribute: 'iconColorOffline', defaultColor: 'red' },
  { id: 'idle', label: 'Engine idle', attribute: 'iconColorIdle', defaultColor: 'yellow' },
];

export const getMotionState = (device, position) => {
  if (!device || device.status !== 'online' || !position) {
    return 'offline';
  }
  const moving = position.attributes?.motion ?? (position.speed || 0) > 0;
  if (moving) {
    return 'moving';
  }
  return position.attributes?.ignition ? 'idle' : 'stopped';
};

export const getIconColor = (device, state) => {
  const config = motionStates.find((item) => item.id === state) || motionStates[2];
  const name = device?.attributes?.[config.attribute];
  return iconColors[name] ? name : config.defaultColor;
};

// Navigation arrow pointing north; the map rotates it by the course.
export const arrowSvg = (color) =>
  `data:image/svg+xml;charset=utf-8,${encodeURIComponent(
    `<svg xmlns="http://www.w3.org/2000/svg" width="48" height="48" viewBox="0 0 48 48">` +
      `<path d="M24 7 L37 39 L24 31.5 L11 39 Z" fill="${color}" stroke="#ffffff" ` +
      `stroke-width="3" stroke-linejoin="round"/></svg>`,
  )}`;
