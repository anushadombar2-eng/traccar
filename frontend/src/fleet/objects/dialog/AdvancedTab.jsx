import { FormControlLabel, Radio, RadioGroup } from '@mui/material';
import { CheckField, DateInput, Field, SelectInput, TextInput, useFieldStyles } from './fields';

const fuelMeasurements = [
  { value: 'l/100km', label: 'l/100km', rate: 'Liters per 100 kilometers', cost: 'Cost for liter' },
  { value: 'mpg', label: 'MPG', rate: 'Miles per gallon', cost: 'Cost for gallon' },
  { value: 'kWh/km', label: 'kWh/km', rate: 'kWh per kilometer', cost: 'Cost for kWh' },
  { value: 'l/h', label: 'l/h', rate: 'Liters per hour', cost: 'Cost for liter' },
  { value: 'km/l', label: 'km/l', rate: 'Kilometers per liter', cost: 'Cost for liter' },
];

const fuelTypes = [
  'Petrol',
  'Diesel',
  'Biodiesel (HVO)',
  'Biogas / Natural gas (CNG / LNG)',
  'Hydrogen',
  'Electric',
  'Ethanol',
  'Hybrid - Petrol/Electric',
  'Hybrid - Diesel/Electric',
  'LPG (Propane gas)',
  'Methanol',
].map((value) => ({ value, label: value }));

const formatOffset = (minutes) => {
  const sign = minutes < 0 ? '-' : '+';
  const absolute = Math.abs(minutes);
  const hours = String(Math.floor(absolute / 60)).padStart(2, '0');
  return `UTC${sign}${hours}:${String(absolute % 60).padStart(2, '0')}`;
};

// Real-world timezone offsets, in minutes.
const timeOffsets = [
  -720, -660, -600, -570, -540, -480, -420, -360, -300, -240, -210, -180, -120, -60, 60, 120, 180,
  210, 240, 270, 300, 330, 345, 360, 390, 420, 480, 525, 540, 570, 600, 630, 660, 720, 765, 780,
  840,
].map((value) => ({ value, label: formatOffset(value) }));

const AdvancedTab = ({ item, setItem, setAttribute, field, admin, groups }) => {
  const { classes } = useFieldStyles();
  const access = field || (() => ({ hidden: false, locked: false }));
  const attributes = item.attributes || {};
  const measurement =
    fuelMeasurements.find((option) => option.value === attributes.fuelMeasurement) ||
    fuelMeasurements[0];

  return (
    <div className={classes.stack}>
      <SelectInput
        label="Group"
        value={item.groupId || ''}
        onChange={(value) => setItem((previous) => ({ ...previous, groupId: Number(value) || 0 }))}
        options={groups.map((group) => ({ value: group.id, label: group.name }))}
        placeholder="Select group..."
        clearable
      />
      <div className={classes.grid}>
        {!access('sim_number').hidden && (
          <TextInput
            label="SIM number"
            value={item.phone}
            onChange={(value) => setItem((previous) => ({ ...previous, phone: value }))}
            placeholder="Insert SIM number..."
            helper="Phone number of the SIM card in the tracker, used for SMS commands."
            disabled={access('sim_number').locked}
          />
        )}
        {!access('installation_date').hidden && (
          <DateInput
            label="Installation date"
            value={attributes.installationDate}
            onChange={(value) => setAttribute('installationDate', value)}
            disabled={access('installation_date').locked}
          />
        )}
        {!access('sim_activation_date').hidden && (
          <DateInput
            label="SIM activation date"
            value={attributes.simActivationDate}
            onChange={(value) => setAttribute('simActivationDate', value)}
            disabled={access('sim_activation_date').locked}
          />
        )}
        {!access('plate_number').hidden && (
          <TextInput
            label="Plate number"
            value={attributes.plateNumber}
            onChange={(value) => setAttribute('plateNumber', value)}
            placeholder="Insert plate number..."
            disabled={access('plate_number').locked}
          />
        )}
        {!access('sim_expiration_date').hidden && (
          <DateInput
            label="SIM expiration date"
            value={attributes.simExpirationDate}
            onChange={(value) => setAttribute('simExpirationDate', value)}
            disabled={access('sim_expiration_date').locked}
          />
        )}
        {!access('registration_number').hidden && (
          <TextInput
            label="Registration/Asset number"
            value={attributes.registrationNumber}
            onChange={(value) => setAttribute('registrationNumber', value)}
            placeholder="Insert registration/asset number..."
            disabled={access('registration_number').locked}
          />
        )}
        {!access('vin').hidden && (
          <TextInput
            label="VIN"
            value={attributes.vin}
            onChange={(value) => setAttribute('vin', value)}
            placeholder="Insert VIN..."
            disabled={access('vin').locked}
          />
        )}
        {!access('object_owner').hidden && (
          <TextInput
            label="Object owner/Manager"
            value={item.contact}
            onChange={(value) => setItem((previous) => ({ ...previous, contact: value }))}
            placeholder="Insert object owner/manager..."
            disabled={access('object_owner').locked}
          />
        )}
        {!access('device_model').hidden && (
          <TextInput
            label="Device model"
            value={item.model}
            onChange={(value) => setItem((previous) => ({ ...previous, model: value }))}
            placeholder="Insert device model..."
            disabled={access('device_model').locked}
          />
        )}
      </div>
      {!access('additional_notes').hidden && (
        <TextInput
          label="Additional notes"
          multiline
          value={attributes.notes}
          onChange={(value) => setAttribute('notes', value)}
          placeholder="Insert additional notes..."
          disabled={access('additional_notes').locked}
        />
      )}
      {!access('comment').hidden && (
        <TextInput
          label="Comment"
          multiline
          value={attributes.comment}
          onChange={(value) => setAttribute('comment', value)}
          placeholder="Insert comment..."
          disabled={access('comment').locked}
        />
      )}
      <CheckField
        label="Show saved command templates only"
        checked={attributes.savedCommandsOnly}
        onChange={(checked) => setAttribute('savedCommandsOnly', checked || undefined)}
      />
      <div className={classes.grid3}>
        <SelectInput
          label="Fuel measurement"
          value={measurement.value}
          onChange={(value) => setAttribute('fuelMeasurement', value)}
          options={fuelMeasurements}
        />
        <TextInput
          label={measurement.rate}
          type="number"
          value={attributes.fuelRate}
          onChange={(value) => setAttribute('fuelRate', value)}
          placeholder={`Insert ${measurement.rate.toLowerCase()}...`}
          htmlInput={{ min: 0, step: 'any' }}
        />
        <TextInput
          label={measurement.cost}
          type="number"
          value={attributes.fuelCost}
          onChange={(value) => setAttribute('fuelCost', value)}
          placeholder={`Insert ${measurement.cost.toLowerCase()}...`}
          htmlInput={{ min: 0, step: 'any' }}
        />
      </div>
      <div className={classes.grid}>
        <SelectInput
          label="Fuel type"
          value={attributes.fuelType || ''}
          onChange={(value) => setAttribute('fuelType', value)}
          options={fuelTypes}
          placeholder="Select fuel type..."
          clearable
        />
        <TextInput
          label="Fuel emissions (g/km)"
          type="number"
          value={attributes.fuelEmissions}
          onChange={(value) => setAttribute('fuelEmissions', value)}
          placeholder="Insert fuel emissions (g/km)..."
          htmlInput={{ min: 0, step: 'any' }}
        />
      </div>
      {!access('forward').hidden && (
        <div className={classes.grid}>
          <TextInput
            label="Forward"
            value={attributes.forwardServers}
            onChange={(value) => setAttribute('forwardServers', value)}
            placeholder="Insert forward..."
            disabled={!admin || access('forward').locked}
            helper={
              admin
                ? 'Copies raw tracker data to other servers. Separate several servers with a semicolon, e.g. 10.0.0.1:6001;10.0.0.2:6001'
                : 'Only administrators can change data forwarding.'
            }
          />
          <Field label="Protocol">
            <RadioGroup
              row
              value={attributes.forwardProtocol || 'tcp'}
              onChange={(event) =>
                setAttribute('forwardProtocol', event.target.value === 'udp' ? 'udp' : undefined)
              }
            >
              <FormControlLabel
                value="tcp"
                control={<Radio size="small" />}
                label="TCP"
                disabled={!admin}
              />
              <FormControlLabel
                value="udp"
                control={<Radio size="small" />}
                label="UDP"
                disabled={!admin}
              />
            </RadioGroup>
          </Field>
        </div>
      )}
      <SelectInput
        label="Time adjustment"
        value={attributes.timeAdjustment != null ? Number(attributes.timeAdjustment) : ''}
        onChange={(value) => setAttribute('timeAdjustment', value === '' ? undefined : value)}
        options={timeOffsets}
        placeholder="Default"
        clearable
        helper="Warning: leave this on Default. Trackers should send time in UTC. Use it only if a tracker is set to local time: choose the timezone of the tracker clock and the server converts it to UTC."
      />
    </div>
  );
};

export default AdvancedTab;
