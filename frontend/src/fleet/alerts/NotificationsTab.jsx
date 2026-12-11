import { Box, Checkbox, IconButton, Tooltip } from '@mui/material';
import PlayArrowIcon from '@mui/icons-material/PlayArrow';
import {
  CheckField,
  Field,
  SelectInput,
  TextInput,
  useFieldStyles,
} from '../objects/dialog/fields';
import { alertSounds, playAlertSound } from '../../common/util/alertSounds';

const popupOptions = [
  { value: 'sticky', label: 'Sticky' },
  { value: '5', label: '5 s' },
  { value: '10', label: '10 s' },
];

const validColor = (value) => /^#([0-9a-f]{3}){1,2}$/i.test(value || '');

// Field with a checkbox in front, as in the GPSWOX notification settings.
const Toggled = ({ label, checked, onToggle, disabled, helper, children }) => (
  <Field label={label} helper={helper}>
    <Box sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
      <Checkbox
        size="small"
        checked={!!checked}
        disabled={disabled}
        onChange={(event) => onToggle(event.target.checked)}
        sx={{ ml: -0.75 }}
      />
      <Box sx={{ flexGrow: 1, minWidth: 0 }}>{children}</Box>
    </Box>
  </Field>
);

const NotificationsTab = ({ channels, setChannels, pushAvailable, emailEnabled }) => {
  const { classes } = useFieldStyles();
  const set = (key, value) => setChannels((previous) => ({ ...previous, [key]: value }));
  const color = channels.color || '';

  return (
    <div className={classes.stack}>
      <TextInput
        label="Color"
        value={color}
        onChange={(value) => set('color', value)}
        placeholder="#000000"
        clearable
        error={color !== '' && !validColor(color)}
        helper="Color of this alert in the events list and popups."
        startAdornment={
          <Box
            sx={{
              position: 'relative',
              width: 22,
              height: 22,
              mr: 1,
              flexShrink: 0,
              borderRadius: '50%',
              border: '1px solid rgba(0, 0, 0, 0.15)',
              backgroundColor: validColor(color) ? color : '#000000',
            }}
          >
            <input
              type="color"
              value={validColor(color) && color.length === 7 ? color : '#000000'}
              onChange={(event) => set('color', event.target.value.toUpperCase())}
              aria-label="Pick alert color"
              style={{
                position: 'absolute',
                inset: 0,
                width: '100%',
                height: '100%',
                opacity: 0,
                padding: 0,
                border: 0,
                cursor: 'pointer',
              }}
            />
          </Box>
        }
      />
      <TextInput
        label="Ignore notifications if repeated in minutes"
        type="number"
        value={channels.ignoreRepeatMinutes}
        onChange={(value) => set('ignoreRepeatMinutes', value)}
        placeholder="Insert ignore notifications if repeated in minutes..."
        clearable
        htmlInput={{ min: 0, step: 1 }}
      />
      <Toggled
        label="Sound notification"
        checked={channels.soundEnabled}
        onToggle={(checked) => set('soundEnabled', checked)}
      >
        <Box sx={{ display: 'flex', alignItems: 'center', gap: 1 }}>
          <Box sx={{ flexGrow: 1 }}>
            <SelectInput
              value={channels.sound}
              onChange={(value) => set('sound', value || 'hint')}
              options={alertSounds}
              disabled={!channels.soundEnabled}
            />
          </Box>
          <Tooltip title="Play">
            <IconButton size="small" onClick={() => playAlertSound(channels.sound)}>
              <PlayArrowIcon fontSize="small" />
            </IconButton>
          </Tooltip>
        </Box>
      </Toggled>
      <Toggled
        label="Popup notification"
        checked={channels.popupEnabled}
        onToggle={(checked) => set('popupEnabled', checked)}
      >
        <SelectInput
          value={channels.popup}
          onChange={(value) => set('popup', value || '10')}
          options={popupOptions}
          disabled={!channels.popupEnabled}
        />
      </Toggled>
      <CheckField
        label={
          pushAvailable
            ? 'App Push notification'
            : 'App Push notification (not set up on this server)'
        }
        checked={pushAvailable && channels.push}
        onChange={(checked) => set('push', checked)}
        disabled={!pushAvailable}
      />
      <Toggled
        label="Email notification"
        checked={channels.emailEnabled}
        onToggle={(checked) => set('emailEnabled', checked)}
        disabled={!emailEnabled}
        helper={
          emailEnabled
            ? 'For multiple emails separate them via semicolon ex.: user@example.com;user1@example.com'
            : 'Email is not set up on this server yet (SMTP settings are needed).'
        }
      >
        <TextInput
          value={channels.emails}
          onChange={(value) => set('emails', value)}
          placeholder="Insert email notification..."
          disabled={!emailEnabled || !channels.emailEnabled}
        />
      </Toggled>
      <Toggled
        label="Webhook notification"
        checked={channels.webhookEnabled}
        onToggle={(checked) => set('webhookEnabled', checked)}
        helper="The URL you would like event data posted to (JSON, HTTP POST)."
      >
        <TextInput
          value={channels.webhookUrl}
          onChange={(value) => set('webhookUrl', value.trim())}
          placeholder="Insert webhook notification..."
          disabled={!channels.webhookEnabled}
          error={
            channels.webhookEnabled &&
            channels.webhookUrl !== '' &&
            !/^https?:\/\/\S+$/i.test(channels.webhookUrl)
          }
        />
      </Toggled>
      <Toggled
        label="Email notification with sharing link"
        checked={channels.shareEnabled}
        onToggle={(checked) => set('shareEnabled', checked)}
        disabled={!emailEnabled}
        helper={
          emailEnabled
            ? 'The email includes a link that shows the object live for 24 hours. Separate several emails via semicolon.'
            : 'Email is not set up on this server yet (SMTP settings are needed).'
        }
      >
        <TextInput
          value={channels.shareEmails}
          onChange={(value) => set('shareEmails', value)}
          placeholder="Insert email notification with sharing link..."
          disabled={!emailEnabled || !channels.shareEnabled}
        />
      </Toggled>
    </div>
  );
};

export default NotificationsTab;
