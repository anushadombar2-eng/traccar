import { useMemo } from 'react';
import { useSelector } from 'react-redux';
import { CheckField, Field, TextInput, useFieldStyles } from '../objects/dialog/fields';
import CheckList from './CheckList';

const DevicesTab = ({ name, setName, deviceIds, setDeviceIds, always, setAlways }) => {
  const { classes } = useFieldStyles();
  const devices = useSelector((state) => state.devices.items);
  const groups = useSelector((state) => state.groups.items);

  const items = useMemo(
    () =>
      Object.values(devices)
        .map((device) => ({
          id: device.id,
          label: device.name,
          groupId: groups[device.groupId] ? device.groupId : 0,
        }))
        .sort((a, b) => a.label.localeCompare(b.label)),
    [devices, groups],
  );

  const sections = useMemo(
    () => [
      ...Object.values(groups)
        .map((group) => ({ id: group.id, label: group.name }))
        .sort((a, b) => a.label.localeCompare(b.label)),
      { id: 0, label: 'Ungrouped' },
    ],
    [groups],
  );

  return (
    <div className={classes.stack}>
      <TextInput
        label="Name"
        required
        value={name}
        onChange={setName}
        placeholder="Insert name..."
      />
      <Field label="Devices">
        <CheckField
          label="All objects, including objects added later"
          checked={always}
          onChange={setAlways}
        />
        {!always && (
          <CheckList
            items={items}
            groups={sections}
            selected={deviceIds}
            onChange={setDeviceIds}
            emptyText="No objects found."
          />
        )}
      </Field>
    </div>
  );
};

export default DevicesTab;
