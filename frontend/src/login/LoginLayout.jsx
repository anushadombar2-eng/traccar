import { Paper, useTheme } from '@mui/material';
import { makeStyles } from 'tss-react/mui';
import LogoImage from './LogoImage';

const useStyles = makeStyles()((theme) => ({
  root: {
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'center',
    minHeight: '100%',
    padding: theme.spacing(2),
    backgroundColor: '#f8fafd',
  },
  paper: {
    width: '100%',
    maxWidth: 416,
    padding: theme.spacing(4),
    borderRadius: 12,
    backgroundColor: '#ffffff',
    boxShadow: '0 8px 30px rgba(15, 23, 42, 0.08)',
    display: 'flex',
    flexDirection: 'column',
    alignItems: 'center',
  },
  logo: {
    marginBottom: theme.spacing(3),
    display: 'flex',
    justifyContent: 'center',
  },
  form: {
    width: '100%',
  },
}));

const LoginLayout = ({ children }) => {
  const { classes } = useStyles();
  const theme = useTheme();
  return (
    <main className={classes.root}>
      <Paper className={classes.paper} elevation={0}>
        <div className={classes.logo}>
          <LogoImage color={theme.palette.primary.main} />
        </div>
        <form className={classes.form}>{children}</form>
      </Paper>
    </main>
  );
};

export default LoginLayout;
