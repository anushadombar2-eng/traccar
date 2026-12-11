import { FormControlLabel, Radio, RadioGroup } from '@mui/material';
import { Field, SelectInput, useFieldStyles } from '../objects/dialog/fields';
import CheckList from '../alerts/CheckList';

const rowOptions = [10, 20, 50, 100].map((value) => ({ value, label: String(value) }));

// "Objects list" tab: columns, sort and page size of the client's objects table.
const ClientObjectsListTab = ({ settings, setSettings, columns }) => {
  const { classes } = useFieldStyles();
  const setValue = (key, value) => setSettings((previous) => ({ ...previous, [key]: value }));

  return (
    <div className={classes.stack}>
      <div className={classes.grid}>
        <SelectInput
          label="Default sort column"
          value={settings.sort}
          onChange={(value) => setValue('sort', value)}
          options={columns.map((column) => ({ value: column.key, label: column.label }))}
        />
        <Field label="Direction">
          <RadioGroup
            row
            value={settings.direction}
            onChange={(event) => setValue('direction', event.target.value)}
          >
            <FormControlLabel value="asc" control={<Radio size="small" />} label="Ascending" />
            <FormControlLabel value="desc" control={<Radio size="small" />} label="Descending" />
          </RadioGroup>
        </Field>
        <SelectInput
          label="Rows per page"
          value={settings.rows}
          onChange={(value) => setValue('rows', Number(value))}
          options={rowOptions}
        />
      </div>
      <Field label="Columns">
        <CheckList
          items={columns.map((column) => ({ id: column.key, label: column.label }))}
          selected={new Set(settings.columns)}
          onChange={(selected) =>
            setValue(
              'columns',
              columns.map((column) => column.key).filter((key) => selected.has(key)),
            )
          }
          maxHeight={260}
        />
      </Field>
      <span className={classes.note}>
        The client opens this table from the objects list on the map.
      </span>
    </div>
  );
};

export default ClientObjectsListTab;
