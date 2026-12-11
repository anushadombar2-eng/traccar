import { Box, Checkbox, FormControlLabel, Radio, RadioGroup, TextField } from '@mui/material';
import {
  CheckField,
  Field,
  SelectInput,
  TextInput,
  useFieldStyles,
} from '../objects/dialog/fields';
import CheckList from '../alerts/CheckList';

// MySQL TIMESTAMP columns stop in January 2038.
const MAX_DATE = '2037-12-31T23:59';

// Checkbox and input in one bordered box, like the GPSWOX limit fields.
const LimitedField = ({ label, enabled, setEnabled, disabled, helper, children }) => {
  const { classes } = useFieldStyles();
  return (
    <Field label={label} helper={helper}>
      <Box
        className={classes.input}
        sx={{
          display: 'flex',
          alignItems: 'center',
          gap: 0.5,
          border: '1px solid #dde3e8',
          borderRadius: 2,
          pl: 0.5,
          backgroundColor: disabled ? '#f1f4f8' : 'background.paper',
          '& .MuiOutlinedInput-notchedOutline': { border: 'none' },
        }}
      >
        <Checkbox
          size="small"
          checked={enabled}
          disabled={disabled}
          onChange={(event) => setEnabled(event.target.checked)}
        />
        {children}
      </Box>
    </Field>
  );
};

const ClientMainTab = ({
  form,
  setForm,
  onRoleChange,
  roles,
  mapItems,
  maps,
  setMaps,
  admin,
  isNew,
  emailEnabled,
  maxExpiration,
}) => {
  const { classes } = useFieldStyles();
  const setValue = (key, value) => setForm((previous) => ({ ...previous, [key]: value }));

  return (
    <div className={classes.stack}>
      <CheckField
        label="Active"
        checked={form.active}
        onChange={(value) => setValue('active', value)}
      />
      <div className={classes.grid}>
        <TextInput
          label="Email"
          required
          value={form.email}
          onChange={(value) => setValue('email', value.trim())}
          placeholder="Insert email..."
          error={!!form.email && !/^[^@\s:]+@[^@\s]+$/.test(form.email)}
        />
        <TextInput
          label="Phone number"
          value={form.phone}
          onChange={(value) => setValue('phone', value)}
          placeholder="Insert phone number..."
        />
      </div>
      <div className={classes.grid}>
        <SelectInput
          label="Group"
          value={form.role}
          onChange={onRoleChange}
          options={roles}
          helper={roles.find((role) => role.value === form.role)?.helper}
        />
      </div>
      <Field label="Available maps">
        <CheckList
          items={mapItems}
          selected={maps}
          onChange={setMaps}
          emptyText="No maps available."
          maxHeight={180}
        />
      </Field>
      <div className={classes.grid}>
        <LimitedField
          label="Devices limit"
          enabled={form.devicesLimited}
          setEnabled={(value) => setValue('devicesLimited', value)}
          disabled={!admin}
          helper={
            admin ? (form.devicesLimited ? null : 'Unlimited.') : 'Only administrators change it.'
          }
        >
          <TextField
            size="small"
            fullWidth
            type="number"
            value={form.deviceLimit}
            disabled={!admin || !form.devicesLimited}
            onChange={(event) => setValue('deviceLimit', event.target.value)}
            slotProps={{ htmlInput: { min: 0, step: 1 } }}
          />
        </LimitedField>
        <LimitedField
          label="Expiration date"
          enabled={form.expirationEnabled}
          setEnabled={(value) => setValue('expirationEnabled', value)}
          disabled={!!maxExpiration && !admin}
          helper={
            maxExpiration && !admin
              ? `Required, at most your own expiration ${maxExpiration.replace('T', ' ')}.`
              : form.expirationEnabled
                ? null
                : 'Never expires.'
          }
        >
          <TextField
            size="small"
            fullWidth
            type="datetime-local"
            value={form.expiration}
            disabled={!form.expirationEnabled}
            onChange={(event) => setValue('expiration', event.target.value)}
            slotProps={{ htmlInput: { max: maxExpiration || MAX_DATE } }}
          />
        </LimitedField>
      </div>
      <Field label="Password">
        <RadioGroup
          row
          value={form.passwordMode}
          onChange={(event) => setValue('passwordMode', event.target.value)}
        >
          {!isNew && (
            <FormControlLabel value="keep" control={<Radio size="small" />} label="Keep current" />
          )}
          <FormControlLabel value="auto" control={<Radio size="small" />} label="Autogenerate" />
          <FormControlLabel value="manual" control={<Radio size="small" />} label="Manual" />
        </RadioGroup>
      </Field>
      {form.passwordMode === 'manual' && (
        <div className={classes.grid}>
          <TextInput
            label="Password"
            type="password"
            value={form.password}
            onChange={(value) => setValue('password', value)}
            placeholder="At least 6 characters"
            error={!!form.password && form.password.length < 6}
          />
          <TextInput
            label="Password confirmation"
            type="password"
            value={form.passwordConfirmation}
            onChange={(value) => setValue('passwordConfirmation', value)}
            error={!!form.passwordConfirmation && form.passwordConfirmation !== form.password}
          />
        </div>
      )}
      {form.passwordMode === 'auto' && (
        <span className={classes.note}>A password is generated and shown after saving.</span>
      )}
      <CheckField
        label={'Send "Account created" email'}
        checked={form.sendEmail}
        onChange={(value) => setValue('sendEmail', value)}
        disabled={!emailEnabled}
      />
      {!emailEnabled && (
        <span className={classes.note}>
          E-mail is not configured on this server, share the login details yourself.
        </span>
      )}
    </div>
  );
};

export default ClientMainTab;
