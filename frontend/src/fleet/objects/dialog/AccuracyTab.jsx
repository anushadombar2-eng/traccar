import { CheckField, TextInput, useFieldStyles } from './fields';

// Speeds are edited in km/h and stored in knots, the unit of the Traccar settings.
const AccuracyTab = ({ form, setForm, field, attributes, setAttribute }) => {
  const { classes } = useFieldStyles();
  const maxSpeed = field ? field('max_speed') : { hidden: false, locked: false };

  const setFormValue = (key, value) => setForm((previous) => ({ ...previous, [key]: value }));

  return (
    <div className={classes.stack}>
      {!maxSpeed.hidden && (
        <CheckField
          label="Check position validity by average speed"
          checked={form.checkValidity}
          onChange={(checked) => setFormValue('checkValidity', checked)}
          disabled={maxSpeed.locked}
        />
      )}
      <div className={classes.grid}>
        {!maxSpeed.hidden && (
          <TextInput
            label="Max speed (km/h)"
            type="number"
            value={form.maxSpeed}
            onChange={(value) => setFormValue('maxSpeed', value)}
            placeholder="Insert max speed..."
            disabled={!form.checkValidity || maxSpeed.locked}
            clearable
            htmlInput={{ min: 1, step: 1 }}
            helper="Drops jumps: a position is ignored when the speed needed to reach it from the previous one is above this value."
          />
        )}
        <TextInput
          label="Min. moving speed in km/h"
          type="number"
          value={form.minMovingSpeed}
          onChange={(value) => setFormValue('minMovingSpeed', value)}
          placeholder="Default"
          clearable
          htmlInput={{ min: 0, step: 'any' }}
          helper="Below this speed the object counts as stopped, which hides GPS drift while parked."
        />
        <TextInput
          label="Min. fuel difference to detect fuel fillings"
          type="number"
          value={attributes.fuelIncreaseThreshold}
          onChange={(value) => setAttribute('fuelIncreaseThreshold', value)}
          placeholder="Disabled"
          clearable
          htmlInput={{ min: 0, step: 'any' }}
        />
        <TextInput
          label="Min. fuel difference to detect fuel thefts"
          type="number"
          value={attributes.fuelDropThreshold}
          onChange={(value) => setAttribute('fuelDropThreshold', value)}
          placeholder="Disabled"
          clearable
          htmlInput={{ min: 0, step: 'any' }}
        />
      </div>
      <span className={classes.note}>
        Fuel differences use the unit of the fuel sensor (liters or percent).
      </span>
    </div>
  );
};

export default AccuracyTab;
