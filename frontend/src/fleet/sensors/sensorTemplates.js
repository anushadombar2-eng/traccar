// Sensor templates of sensor groups. A template becomes a Traccar computed attribute; the
// expressions use "??" so positions without the parameter do not raise errors.
export const sensorTypes = [
  { value: 'number', label: 'Number' },
  { value: 'boolean', label: 'On/Off' },
  { value: 'string', label: 'Text' },
];

export const sensorPresets = [
  { name: 'Ignition', attribute: 'ignition', type: 'boolean', expression: 'ignition ?? null' },
  { name: 'ACC', attribute: 'acc', type: 'boolean', expression: 'ignition ?? null' },
  {
    name: 'Engine',
    attribute: 'engine',
    type: 'boolean',
    expression: '(rpm ?? null) == null ? (ignition ?? null) : rpm > 0',
  },
  { name: 'Movement', attribute: 'motion', type: 'boolean', expression: 'motion ?? null' },
  { name: 'Door', attribute: 'door', type: 'boolean', expression: 'door ?? null' },
  {
    name: 'Fuel level',
    attribute: 'fuelLevel',
    type: 'number',
    expression: 'fuelLevel ?? null',
    unit: '%',
  },
  { name: 'Fuel tank', attribute: 'fuel', type: 'number', expression: 'fuel ?? null', unit: 'L' },
  {
    name: 'Fuel used',
    attribute: 'fuelUsed',
    type: 'number',
    expression: 'fuelUsed ?? null',
    unit: 'L',
  },
  {
    name: 'Fuel consumption',
    attribute: 'fuelConsumption',
    type: 'number',
    expression: 'fuelConsumption ?? null',
    unit: 'L/h',
  },
  {
    name: 'Odometer',
    attribute: 'odometerKm',
    type: 'number',
    expression:
      '(odometer ?? (totalDistance ?? null)) == null ? null : (odometer ?? totalDistance) / 1000.0',
    unit: 'km',
  },
  {
    name: 'External power',
    attribute: 'power',
    type: 'number',
    expression: 'power ?? null',
    unit: 'V',
  },
  {
    name: 'Battery',
    attribute: 'battery',
    type: 'number',
    expression: 'battery ?? null',
    unit: 'V',
  },
  {
    name: 'Battery level',
    attribute: 'batteryLevel',
    type: 'number',
    expression: 'batteryLevel ?? null',
    unit: '%',
  },
  { name: 'GSM signal', attribute: 'rssi', type: 'number', expression: 'rssi ?? null' },
  { name: 'Satellites', attribute: 'sat', type: 'number', expression: 'sat ?? null' },
  {
    name: 'Temperature',
    attribute: 'temp1',
    type: 'number',
    expression: 'temp1 ?? (deviceTemp ?? null)',
    unit: '°C',
  },
  { name: 'SOS', attribute: 'sos', type: 'boolean', expression: "(alarm ?? '').contains('sos')" },
  {
    name: 'Engine hours',
    attribute: 'engineHours',
    type: 'number',
    expression: '(hours ?? null) == null ? null : hours / 3600000.0',
    unit: 'h',
  },
  {
    name: 'Harsh braking',
    attribute: 'harshBraking',
    type: 'boolean',
    expression: "(alarm ?? '').contains('hardBraking')",
  },
  {
    name: 'Harsh acceleration',
    attribute: 'harshAcceleration',
    type: 'boolean',
    expression: "(alarm ?? '').contains('hardAcceleration')",
  },
  {
    name: 'Driver ID',
    attribute: 'driverUniqueId',
    type: 'string',
    expression: 'driverUniqueId ?? null',
  },
  {
    name: 'Digital input 1',
    attribute: 'input1',
    type: 'boolean',
    expression: '(in1 ?? null) == null ? null : in1 == true',
  },
  {
    name: 'Analog input 1',
    attribute: 'analog1',
    type: 'number',
    expression: 'adc1 ?? null',
    unit: 'V',
  },
];

export const validIdentifier = (value) => /^[A-Za-z_][A-Za-z0-9_]*$/.test(value || '');

// Computed attribute of a template, as stored by Traccar.
export const templateAttribute = (template) => ({
  description: template.unit ? `${template.name} (${template.unit})` : template.name,
  attribute: template.attribute,
  expression: template.expression,
  type: template.type,
});

export const groupSensors = (group) =>
  Array.isArray(group?.attributes?.sensors) ? group.attributes.sensors : [];
