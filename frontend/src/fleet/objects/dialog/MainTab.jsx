import dayjs from 'dayjs';
import { AutocompleteInput, CheckField, DateInput, TextInput, useFieldStyles } from './fields';
import { apnPresets, manufacturers } from './activation';

const MainTab = ({ item, setItem, field, manager, activation, setActivation, protocols }) => {
  const { classes } = useFieldStyles();
  const access = field || (() => ({ hidden: false, locked: false }));

  const setActivationValue = (key, value) =>
    setActivation((previous) => ({ ...previous, [key]: value }));

  const manufacturer = manufacturers.find((option) => option.id === activation.manufacturer);

  return (
    <div className={classes.stack}>
      <CheckField
        label="Active"
        checked={!item.disabled}
        onChange={(checked) => setItem((previous) => ({ ...previous, disabled: !checked }))}
        disabled={!manager}
      />
      <TextInput
        label="Name"
        required
        value={item.name}
        onChange={(value) => setItem((previous) => ({ ...previous, name: value }))}
        placeholder="Insert name..."
        disabled={access('name').locked}
      />
      {!access('imei').hidden && (
        <TextInput
          label="IMEI"
          required
          value={item.uniqueId}
          onChange={(value) => setItem((previous) => ({ ...previous, uniqueId: value.trim() }))}
          placeholder="Insert IMEI..."
          helper="The tracker identifier, usually the 15-digit IMEI printed on the device label."
          disabled={access('imei').locked}
        />
      )}
      {!access('expiration_date').hidden && (
        <DateInput
          label="Expiration date"
          value={item.expirationTime ? dayjs(item.expirationTime).format('YYYY-MM-DD') : ''}
          onChange={(value) =>
            setItem((previous) => ({
              ...previous,
              expirationTime: value ? dayjs(value).endOf('day').toISOString() : null,
            }))
          }
          disabled={!manager}
          helper={item.expirationTime ? null : 'Unlimited when empty.'}
        />
      )}
      <CheckField
        label="GPS device activation"
        checked={activation.enabled}
        onChange={(checked) => setActivationValue('enabled', checked)}
      />
      {activation.enabled && (
        <>
          <AutocompleteInput
            label="Device manufacturer"
            value={activation.manufacturer}
            onChange={(value) => setActivationValue('manufacturer', value)}
            options={manufacturers.map((option) => ({ value: option.id, label: option.label }))}
            placeholder="Select device manufacturer..."
            helper="If the GPS device is not in the list, choose Other and configure it manually."
          />
          {manufacturer?.id === 'other' && (
            <AutocompleteInput
              label="Protocol"
              value={activation.protocol}
              onChange={(value) => setActivationValue('protocol', value)}
              options={protocols.map((option) => ({
                value: option.protocol,
                label: `${option.protocol} (port ${option.port})`,
              }))}
              placeholder="Select protocol..."
            />
          )}
          <AutocompleteInput
            label="APN configuration"
            value={activation.apnPreset}
            onChange={(value) => {
              const preset = apnPresets.find((option) => option.id === value);
              setActivation((previous) => ({
                ...previous,
                apnPreset: value,
                ...(preset ? { apn: preset.apn, apnUser: '', apnPassword: '' } : {}),
              }));
            }}
            options={apnPresets.map((option) => ({
              value: option.id,
              label: `${option.label} (${option.apn})`,
            }))}
            placeholder="Select APN configuration..."
          />
          <TextInput
            label="APN name"
            value={activation.apn}
            onChange={(value) => setActivationValue('apn', value.trim())}
            placeholder="Insert APN name..."
          />
          <div className={classes.grid}>
            <TextInput
              label="APN username"
              value={activation.apnUser}
              onChange={(value) => setActivationValue('apnUser', value)}
              placeholder="Insert APN username..."
            />
            <TextInput
              label="APN password"
              type="password"
              value={activation.apnPassword}
              onChange={(value) => setActivationValue('apnPassword', value)}
              placeholder="Insert APN password..."
            />
          </div>
        </>
      )}
    </div>
  );
};

export default MainTab;
