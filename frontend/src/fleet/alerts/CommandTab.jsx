import { Box } from '@mui/material';
import BaseCommandView from '../../settings/components/BaseCommandView';
import { CheckField, useFieldStyles } from '../objects/dialog/fields';

// Sends a command to the object each time the alert triggers, e.g. engine stop on SOS.
const CommandTab = ({ command, setCommand, active, setActive, limitCommands }) => {
  const { classes } = useFieldStyles();

  if (limitCommands) {
    return <span className={classes.note}>Your account cannot send commands.</span>;
  }

  return (
    <div className={classes.stack}>
      <CheckField label="Active" checked={active} onChange={setActive} />
      <Box
        sx={{
          display: 'flex',
          flexDirection: 'column',
          gap: 2,
          opacity: active ? 1 : 0.5,
          pointerEvents: active ? 'auto' : 'none',
        }}
      >
        <BaseCommandView item={command} setItem={setCommand} />
      </Box>
      <span className={classes.note}>
        The command is sent once per alert to the object that triggered it. Check that your trackers
        support the chosen command.
      </span>
    </div>
  );
};

export default CommandTab;
