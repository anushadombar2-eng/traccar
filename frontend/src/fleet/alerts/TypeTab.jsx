import { useSelector } from 'react-redux';
import { Box } from '@mui/material';
import { useTranslation, useTranslationKeys } from '../../common/components/LocalizationProvider';
import { unprefixString } from '../../common/util/stringUtils';
import {
  CheckField,
  Field,
  SelectInput,
  TextInput,
  useFieldStyles,
} from '../objects/dialog/fields';
import CheckList from './CheckList';
import { alertTypes, findAlertType } from './alertTypes';

const toSet = (value) => new Set((value || '').split(',').filter(Boolean));
const fromSet = (set) => [...set].join(',');

const TypeTab = ({ typeId, setTypeId, params, setParams, points }) => {
  const { classes } = useFieldStyles();
  const t = useTranslation();
  const geofences = useSelector((state) => state.geofences.items);
  const drivers = useSelector((state) => state.drivers.items);

  const alarms = useTranslationKeys((key) => key.startsWith('alarm'))
    .map((key) => ({ id: unprefixString('alarm', key), label: t(key) }))
    .sort((a, b) => a.label.localeCompare(b.label));

  const alertType = findAlertType(typeId);
  const setParam = (key, value) => setParams((previous) => ({ ...previous, [key]: value }));

  const listItems = (kind) => {
    switch (kind) {
      case 'geofences':
        return Object.values(geofences).map((item) => ({ id: String(item.id), label: item.name }));
      case 'drivers':
        return Object.values(drivers).map((item) => ({
          id: item.uniqueId,
          label: item.name,
          secondary: item.uniqueId,
        }));
      case 'points':
        return points.map((item) => ({ id: String(item.id), label: item.name }));
      default:
        return alarms;
    }
  };

  const renderField = (field) => {
    if (field.visible && !field.visible(params)) {
      return null;
    }
    const value = params[field.key] ?? field.defaultValue ?? '';
    switch (field.kind) {
      case 'number':
        return (
          <TextInput
            key={field.key}
            label={field.label}
            required={field.required}
            type="number"
            value={value}
            onChange={(newValue) => setParam(field.key, newValue)}
            placeholder={`Insert ${field.label.replace(/\s*\(.*\)$/, '').toLowerCase()}...`}
            helper={field.helper}
            htmlInput={{ min: field.min ?? 0, step: 'any' }}
          />
        );
      case 'select':
        return (
          <SelectInput
            key={field.key}
            label={field.label}
            value={value}
            onChange={(newValue) => setParam(field.key, newValue || field.defaultValue)}
            options={field.options}
            helper={field.helper}
          />
        );
      case 'multiselect': {
        const selected = toSet(value);
        return (
          <Field key={field.key} label={field.label} helper={field.helper}>
            <Box sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', sm: '1fr 1fr' } }}>
              {field.options.map((option) => (
                <CheckField
                  key={option.value}
                  label={option.label}
                  checked={selected.has(option.value)}
                  onChange={(checked) => {
                    const next = new Set(selected);
                    if (checked) {
                      next.add(option.value);
                    } else {
                      next.delete(option.value);
                    }
                    setParam(field.key, fromSet(next));
                  }}
                />
              ))}
            </Box>
          </Field>
        );
      }
      default:
        return (
          <Field key={field.key} label={field.label} helper={field.helper}>
            <CheckList
              items={listItems(field.kind)}
              selected={toSet(value)}
              onChange={(next) => setParam(field.key, fromSet(next))}
            />
          </Field>
        );
    }
  };

  return (
    <div className={classes.stack}>
      <SelectInput
        label="Type"
        value={typeId || ''}
        onChange={(value) => setTypeId(value || null)}
        options={alertTypes.map((item) => ({ value: item.id, label: item.label }))}
        placeholder="Select type..."
      />
      {alertType?.fields.map(renderField)}
      {alertType?.id === 'sos' && (
        <span className={classes.note}>Alerts when a tracker reports an SOS alarm.</span>
      )}
    </div>
  );
};

export default TypeTab;
