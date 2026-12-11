import { useState } from 'react';
import {
  Autocomplete,
  Checkbox,
  FormControlLabel,
  IconButton,
  InputAdornment,
  MenuItem,
  TextField,
  Typography,
} from '@mui/material';
import { makeStyles } from 'tss-react/mui';
import CloseIcon from '@mui/icons-material/Close';
import VisibilityIcon from '@mui/icons-material/Visibility';
import VisibilityOffIcon from '@mui/icons-material/VisibilityOff';

// Form building blocks for the object dialog: label above the input, as in the GPSWOX layout.

export const useFieldStyles = makeStyles()((theme) => ({
  field: {
    display: 'flex',
    flexDirection: 'column',
    minWidth: 0,
  },
  label: {
    fontSize: '0.8125rem',
    fontWeight: 600,
    color: theme.palette.text.primary,
    marginBottom: theme.spacing(0.75),
  },
  required: {
    color: theme.palette.error.main,
    marginLeft: 2,
  },
  input: {
    '& .MuiOutlinedInput-root': {
      backgroundColor: theme.palette.background.paper,
      borderRadius: 8,
      fontSize: '0.875rem',
    },
    '& .MuiOutlinedInput-root.Mui-disabled': {
      backgroundColor: '#f1f4f8',
    },
    '& .MuiOutlinedInput-notchedOutline': {
      borderColor: '#dde3e8',
    },
  },
  helper: {
    fontSize: '0.8125rem',
    color: theme.palette.text.secondary,
    marginTop: theme.spacing(0.75),
    lineHeight: 1.45,
  },
  stack: {
    display: 'flex',
    flexDirection: 'column',
    gap: theme.spacing(2),
  },
  grid: {
    display: 'grid',
    gridTemplateColumns: 'repeat(2, minmax(0, 1fr))',
    gap: theme.spacing(2),
    [theme.breakpoints.down('sm')]: {
      gridTemplateColumns: 'minmax(0, 1fr)',
    },
  },
  grid3: {
    display: 'grid',
    gridTemplateColumns: 'repeat(3, minmax(0, 1fr))',
    gap: theme.spacing(2),
    [theme.breakpoints.down('sm')]: {
      gridTemplateColumns: 'minmax(0, 1fr)',
    },
  },
  span: {
    gridColumn: '1 / -1',
  },
  check: {
    marginLeft: -6,
    '& .MuiFormControlLabel-label': {
      fontSize: '0.875rem',
      fontWeight: 500,
    },
  },
  note: {
    fontSize: '0.8125rem',
    color: theme.palette.text.secondary,
  },
}));

export const Field = ({ label, required, helper, className, children }) => {
  const { classes, cx } = useFieldStyles();
  return (
    <div className={cx(classes.field, className)}>
      {label && (
        <Typography component="label" className={classes.label}>
          {label}
          {required && <span className={classes.required}>*</span>}
        </Typography>
      )}
      {children}
      {helper && <Typography className={classes.helper}>{helper}</Typography>}
    </div>
  );
};

const clearAdornment = (onClear) => (
  <InputAdornment position="end">
    <IconButton size="small" edge="end" onClick={onClear} aria-label="Clear">
      <CloseIcon sx={{ fontSize: 16 }} />
    </IconButton>
  </InputAdornment>
);

export const TextInput = ({
  label,
  required,
  helper,
  className,
  value,
  onChange,
  placeholder,
  type = 'text',
  disabled,
  multiline,
  clearable,
  error,
  startAdornment,
  htmlInput,
}) => {
  const { classes } = useFieldStyles();
  const [visible, setVisible] = useState(false);
  const password = type === 'password';
  let endAdornment = null;
  if (password) {
    endAdornment = (
      <InputAdornment position="end">
        <IconButton size="small" edge="end" onClick={() => setVisible(!visible)}>
          {visible ? (
            <VisibilityOffIcon sx={{ fontSize: 18 }} />
          ) : (
            <VisibilityIcon sx={{ fontSize: 18 }} />
          )}
        </IconButton>
      </InputAdornment>
    );
  } else if (clearable && !disabled && value !== '' && value != null) {
    endAdornment = clearAdornment(() => onChange(''));
  }
  return (
    <Field label={label} required={required} helper={helper} className={className}>
      <TextField
        className={classes.input}
        size="small"
        fullWidth
        value={value ?? ''}
        onChange={(event) => onChange(event.target.value)}
        placeholder={placeholder}
        type={password && visible ? 'text' : type}
        disabled={disabled}
        multiline={multiline}
        minRows={multiline ? 2 : undefined}
        error={error}
        slotProps={{
          input: { endAdornment, startAdornment },
          htmlInput,
        }}
      />
    </Field>
  );
};

export const SelectInput = ({
  label,
  helper,
  className,
  value,
  onChange,
  options,
  placeholder,
  disabled,
  clearable,
  renderOption,
}) => {
  const { classes } = useFieldStyles();
  const selected = options.find((option) => option.value === value);
  return (
    <Field label={label} helper={helper} className={className}>
      <TextField
        select
        className={classes.input}
        size="small"
        fullWidth
        value={selected ? value : ''}
        onChange={(event) => onChange(event.target.value)}
        disabled={disabled}
        slotProps={{
          select: {
            displayEmpty: true,
            renderValue: (current) => {
              const option = options.find((item) => item.value === current);
              if (!option) {
                return (
                  <span style={{ color: '#9aa4b2', fontSize: '0.8125rem' }}>{placeholder}</span>
                );
              }
              return renderOption ? renderOption(option) : option.label;
            },
          },
          input: {
            endAdornment:
              clearable && selected && !disabled ? (
                <InputAdornment position="end" sx={{ mr: 3 }}>
                  <IconButton size="small" onClick={() => onChange('')} aria-label="Clear">
                    <CloseIcon sx={{ fontSize: 16 }} />
                  </IconButton>
                </InputAdornment>
              ) : undefined,
          },
        }}
      >
        {options.map((option) => (
          <MenuItem key={String(option.value)} value={option.value} dense>
            {renderOption ? renderOption(option) : option.label}
          </MenuItem>
        ))}
      </TextField>
    </Field>
  );
};

export const AutocompleteInput = ({
  label,
  helper,
  className,
  value,
  onChange,
  options,
  placeholder,
  disabled,
}) => {
  const { classes } = useFieldStyles();
  return (
    <Field label={label} helper={helper} className={className}>
      <Autocomplete
        size="small"
        options={options}
        value={options.find((option) => option.value === value) || null}
        onChange={(_, option) => onChange(option ? option.value : '')}
        getOptionLabel={(option) => option.label}
        isOptionEqualToValue={(option, selected) => option.value === selected.value}
        disabled={disabled}
        renderInput={(params) => (
          <TextField {...params} className={classes.input} placeholder={placeholder} />
        )}
      />
    </Field>
  );
};

export const DateInput = ({ label, helper, className, value, onChange, disabled }) => {
  const { classes } = useFieldStyles();
  return (
    <Field label={label} helper={helper} className={className}>
      <TextField
        className={classes.input}
        size="small"
        fullWidth
        type="date"
        value={value || ''}
        onChange={(event) => onChange(event.target.value)}
        disabled={disabled}
        slotProps={{
          input: {
            endAdornment: value && !disabled ? clearAdornment(() => onChange('')) : null,
          },
        }}
      />
    </Field>
  );
};

export const CheckField = ({ label, checked, onChange, disabled }) => {
  const { classes } = useFieldStyles();
  return (
    <FormControlLabel
      className={classes.check}
      control={
        <Checkbox
          size="small"
          checked={!!checked}
          onChange={(event) => onChange(event.target.checked)}
          disabled={disabled}
        />
      }
      label={label}
      disabled={disabled}
    />
  );
};
