import { useState } from 'react';
import {
  Box,
  Button,
  CircularProgress,
  IconButton,
  InputAdornment,
  TextField,
  Tooltip,
} from '@mui/material';
import ContentCopyIcon from '@mui/icons-material/ContentCopy';
import KeyIcon from '@mui/icons-material/VpnKey';
import { useCatch } from '../../reactHelper';
import fetchOrThrow from '../../common/util/fetchOrThrow';
import { Field, useFieldStyles } from '../objects/dialog/fields';

// "API" tab: an API hash (access token) of the client for the GPSWOX compatible API.
const ClientApiTab = ({ userId }) => {
  const { classes } = useFieldStyles();
  const [hash, setHash] = useState('');
  const [loading, setLoading] = useState(false);
  const [copied, setCopied] = useState(false);

  const generate = useCatch(async () => {
    setLoading(true);
    try {
      const response = await fetchOrThrow(`api/users/${userId}/token`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
        body: '',
      });
      setHash(await response.text());
      setCopied(false);
    } finally {
      setLoading(false);
    }
  });

  const copy = async () => {
    await navigator.clipboard?.writeText(hash);
    setCopied(true);
  };

  if (!userId) {
    return <span className={classes.note}>Save the client first to create an API hash.</span>;
  }

  return (
    <div className={classes.stack}>
      <Field
        label="API hash"
        helper="Valid for one year, or until the account expires. Send it as user_api_hash, for example GET /api/get_devices?user_api_hash=..."
      >
        <TextField
          className={classes.input}
          size="small"
          fullWidth
          value={hash}
          placeholder="Generate an API hash..."
          slotProps={{
            input: {
              readOnly: true,
              endAdornment: hash ? (
                <InputAdornment position="end">
                  <Tooltip title={copied ? 'Copied' : 'Copy'}>
                    <IconButton size="small" edge="end" onClick={copy} aria-label="Copy API hash">
                      <ContentCopyIcon sx={{ fontSize: 16 }} />
                    </IconButton>
                  </Tooltip>
                </InputAdornment>
              ) : null,
            },
          }}
        />
      </Field>
      <Box>
        <Button
          variant="outlined"
          onClick={generate}
          disabled={loading}
          startIcon={loading ? <CircularProgress size={16} /> : <KeyIcon />}
        >
          {hash ? 'Generate new API hash' : 'Generate API hash'}
        </Button>
      </Box>
    </div>
  );
};

export default ClientApiTab;
