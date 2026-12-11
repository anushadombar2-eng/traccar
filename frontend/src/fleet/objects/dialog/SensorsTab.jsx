import { useState } from 'react';
import { Alert, Autocomplete, Box, Button, Checkbox, TextField, Typography } from '@mui/material';
import TuneIcon from '@mui/icons-material/Tune';
import { useCatch } from '../../../reactHelper';
import fetchOrThrow from '../../../common/util/fetchOrThrow';
import { Field, useFieldStyles } from './fields';
import { groupSensors, templateAttribute } from '../../sensors/sensorTemplates';

const sameAttribute = (sensor, attribute) =>
  sensor.description === attribute.description &&
  sensor.attribute === attribute.attribute &&
  sensor.expression === attribute.expression &&
  sensor.type === attribute.type;

// Sensors are Traccar computed attributes linked to the object. A sensor group adds a set of them;
// sensors of a group are shared, so an object reuses the computed attribute of the same sensor.
const SensorsTab = ({
  item,
  sensors,
  setSensors,
  sensorGroups,
  selected,
  setSelected,
  devices,
  admin,
  onOpenSensors,
}) => {
  const { classes } = useFieldStyles();
  const [message, setMessage] = useState(null);
  const [busy, setBusy] = useState(false);

  const addSensors = (ids) => setSelected((previous) => new Set([...previous, ...ids]));

  const applyGroup = async (group) => {
    const templates = groupSensors(group);
    const known = [...sensors];
    const ids = [];
    for (const template of templates) {
      const attribute = templateAttribute(template);
      let sensor = known.find((candidate) => sameAttribute(candidate, attribute));
      if (!sensor) {
        const response = await fetchOrThrow('api/attributes/computed', {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify(attribute),
        });
        sensor = await response.json();
        known.push(sensor);
      }
      ids.push(sensor.id);
    }
    setSensors(known);
    addSensors(ids);
    setMessage(
      `${ids.length} sensor${ids.length === 1 ? '' : 's'} of "${group.name}" selected. Save the object to add them.`,
    );
  };

  const copyFrom = async (deviceId) => {
    const response = await fetchOrThrow(`api/attributes/computed?deviceId=${deviceId}`);
    const items = await response.json();
    addSensors(items.map((sensor) => sensor.id));
    setMessage(`${items.length} sensors of the object selected. Save the object to add them.`);
  };

  const choose = useCatch(async (option) => {
    if (!option) {
      return;
    }
    setBusy(true);
    try {
      if (option.group) {
        await applyGroup(option.group);
      } else {
        await copyFrom(option.deviceId);
      }
    } finally {
      setBusy(false);
    }
  });

  const options = [
    ...sensorGroups.map((group) => ({
      key: `group-${group.id}`,
      label: group.name,
      count: groupSensors(group).length,
      group,
      section: 'Sensor groups',
    })),
    ...Object.values(devices)
      .filter((device) => device.id !== item.id)
      .map((device) => ({
        key: `device-${device.id}`,
        label: `Copy sensors from ${device.name}`,
        deviceId: device.id,
        section: 'Objects',
      })),
  ];

  const toggle = (sensorId, checked) => {
    setSelected((previous) => {
      const next = new Set(previous);
      if (checked) {
        next.add(sensorId);
      } else {
        next.delete(sensorId);
      }
      return next;
    });
  };

  const visible = admin ? sensors : sensors.filter((sensor) => selected.has(sensor.id));

  return (
    <div className={classes.stack}>
      {admin && (
        <Field
          label="Sensor group"
          helper="Adds all sensors of the group to this object. Groups are managed in Admin, Sensor groups."
        >
          <Autocomplete
            size="small"
            options={options}
            groupBy={(option) => option.section}
            value={null}
            disabled={busy}
            onChange={(_, option) => choose(option)}
            getOptionLabel={(option) => option.label}
            getOptionKey={(option) => option.key}
            getOptionDisabled={(option) => option.group && option.count === 0}
            renderOption={({ key, ...props }, option) => (
              <li key={key} {...props}>
                <Box sx={{ display: 'flex', width: '100%', gap: 1 }}>
                  <span style={{ flexGrow: 1 }}>{option.label}</span>
                  {option.group && (
                    <Typography
                      component="span"
                      sx={{ fontSize: '0.75rem', color: 'text.secondary' }}
                    >
                      {option.count
                        ? `${option.count} sensor${option.count === 1 ? '' : 's'}`
                        : 'empty'}
                    </Typography>
                  )}
                </Box>
              </li>
            )}
            renderInput={(params) => (
              <TextField
                {...params}
                className={classes.input}
                placeholder="Select sensor group..."
              />
            )}
          />
        </Field>
      )}
      {message && (
        <Alert severity="success" onClose={() => setMessage(null)} sx={{ py: 0 }}>
          {message}
        </Alert>
      )}
      <Box
        sx={{
          border: '1px solid #dde3e8',
          borderRadius: 2,
          p: 1,
          maxHeight: 320,
          overflowY: 'auto',
        }}
      >
        {visible.map((sensor) => (
          <Box
            key={sensor.id}
            component="label"
            sx={{ display: 'flex', alignItems: 'center', gap: 1, py: 0.25 }}
          >
            <Checkbox
              size="small"
              checked={selected.has(sensor.id)}
              disabled={!admin}
              onChange={(event) => toggle(sensor.id, event.target.checked)}
            />
            <Box sx={{ minWidth: 0 }}>
              <Typography sx={{ fontSize: '0.875rem', fontWeight: 500 }} noWrap>
                {sensor.description || sensor.attribute}
              </Typography>
              <Typography sx={{ fontSize: '0.75rem', color: 'text.secondary' }} noWrap>
                {sensor.attribute} = {sensor.expression}
              </Typography>
            </Box>
          </Box>
        ))}
        {!visible.length && (
          <Typography sx={{ fontSize: '0.875rem', color: 'text.secondary', p: 1 }}>
            No sensors yet.
          </Typography>
        )}
      </Box>
      {!admin && (
        <span className={classes.note}>Only administrators can add or remove sensors.</span>
      )}
      {admin &&
        (item.id ? (
          <Box>
            <Button variant="outlined" startIcon={<TuneIcon />} onClick={onOpenSensors}>
              Create and edit sensors
            </Button>
          </Box>
        ) : (
          <span className={classes.note}>Save the object first to create new sensors for it.</span>
        ))}
    </div>
  );
};

export default SensorsTab;
