import { Box, Paper, Typography } from '@mui/material';
import { makeStyles } from 'tss-react/mui';
import PageLayout from '../common/components/PageLayout';

const useStyles = makeStyles()((theme) => ({
  root: {
    display: 'flex',
    flexDirection: 'column',
    gap: theme.spacing(2),
    padding: theme.spacing(2),
    [theme.breakpoints.up('md')]: {
      padding: theme.spacing(3),
    },
  },
  header: {
    display: 'flex',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: theme.spacing(2),
    flexWrap: 'wrap',
  },
  content: {
    padding: theme.spacing(2),
  },
}));

const FleetPage = ({ title, subtitle, actions, children }) => {
  const { classes } = useStyles();
  return (
    <PageLayout menu={null} breadcrumbs={[title]} showBack={false}>
      <div className={classes.root}>
        <div className={classes.header}>
          <Box>
            <Typography variant="h5" sx={{ fontWeight: 700 }}>
              {title}
            </Typography>
            {subtitle && (
              <Typography variant="body2" color="text.secondary">
                {subtitle}
              </Typography>
            )}
          </Box>
          {actions}
        </div>
        <Paper variant="outlined" className={classes.content}>
          {children}
        </Paper>
      </div>
    </PageLayout>
  );
};

export default FleetPage;
