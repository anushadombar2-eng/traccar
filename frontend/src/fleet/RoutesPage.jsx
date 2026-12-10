import { Box, Card, CardActionArea, CardContent, Typography } from '@mui/material';
import HistoryIcon from '@mui/icons-material/History';
import RouteIcon from '@mui/icons-material/Route';
import DrawIcon from '@mui/icons-material/Draw';
import { useNavigate } from 'react-router-dom';
import FleetPage from './FleetPage';

const RoutesPage = () => {
  const navigate = useNavigate();
  const items = [
    {
      title: 'Route history',
      description: 'Review positions and route points for an object',
      icon: <HistoryIcon color="primary" />,
      path: '/reports/route',
    },
    {
      title: 'Trip replay',
      description: 'Replay movement on the map',
      icon: <RouteIcon color="primary" />,
      path: '/replay',
    },
    {
      title: 'Geofences and routes',
      description: 'Draw geofences and route corridors',
      icon: <DrawIcon color="primary" />,
      path: '/geofences',
    },
  ];
  return (
    <FleetPage title="Routes" subtitle="Route history, replay, and geofenced corridors">
      <Box
        sx={{ display: 'grid', gridTemplateColumns: { xs: '1fr', md: 'repeat(3, 1fr)' }, gap: 2 }}
      >
        {items.map((item) => (
          <Card key={item.title} variant="outlined">
            <CardActionArea onClick={() => navigate(item.path)}>
              <CardContent>
                {item.icon}
                <Typography variant="h6" sx={{ mt: 1 }}>
                  {item.title}
                </Typography>
                <Typography variant="body2" color="text.secondary">
                  {item.description}
                </Typography>
              </CardContent>
            </CardActionArea>
          </Card>
        ))}
      </Box>
    </FleetPage>
  );
};

export default RoutesPage;
