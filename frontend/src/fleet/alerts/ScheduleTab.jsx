import { useEffect, useRef } from 'react';
import { Box, Button } from '@mui/material';
import { useTheme } from '@mui/material/styles';
import { CheckField, useFieldStyles } from '../objects/dialog/fields';

const FULL_DAY = 0xffffff;
const dayLabels = ['M', 'T', 'W', 'T', 'F', 'S', 'S'];
const hours = Array.from({ length: 24 }, (_, hour) => hour);

const presets = {
  Workdays: [FULL_DAY, FULL_DAY, FULL_DAY, FULL_DAY, FULL_DAY, 0, 0],
  Weekend: [0, 0, 0, 0, 0, FULL_DAY, FULL_DAY],
  Always: Array(7).fill(FULL_DAY),
};

// Weekly hour grid: the alert notifies only in the marked hours of the alert timezone.
const ScheduleTab = ({ schedule, setSchedule, timezone, title = 'Schedule', note }) => {
  const { classes } = useFieldStyles();
  const theme = useTheme();
  const paintRef = useRef(null);

  useEffect(() => {
    const stop = () => {
      paintRef.current = null;
    };
    window.addEventListener('pointerup', stop);
    return () => window.removeEventListener('pointerup', stop);
  }, []);

  const isSet = (day, hour) => (schedule.days[day] & (1 << hour)) !== 0;

  const setCell = (day, hour, value) => {
    setSchedule((previous) => {
      const days = [...previous.days];
      days[day] = value ? days[day] | (1 << hour) : days[day] & ~(1 << hour);
      return { ...previous, days };
    });
  };

  const disabled = !schedule.enabled;

  return (
    <div className={classes.stack}>
      <CheckField
        label={title}
        checked={schedule.enabled}
        onChange={(checked) => setSchedule({ ...schedule, enabled: checked })}
      />
      <Box
        sx={{
          border: '1px solid #dde3e8',
          borderRadius: 2,
          overflow: 'hidden',
          opacity: disabled ? 0.55 : 1,
        }}
      >
        <Box sx={{ display: 'flex', gap: 1, p: 1, flexWrap: 'wrap' }}>
          {Object.entries(presets).map(([label, days]) => (
            <Button
              key={label}
              variant="outlined"
              size="small"
              disabled={disabled}
              onClick={() => setSchedule({ ...schedule, days })}
              sx={{ borderColor: '#dde3e8', color: 'text.secondary' }}
            >
              {label}
            </Button>
          ))}
        </Box>
        <Box sx={{ overflowX: 'auto' }}>
          <Box
            sx={{
              display: 'grid',
              gridTemplateColumns: '48px repeat(24, minmax(16px, 1fr))',
              minWidth: 480,
              userSelect: 'none',
              touchAction: 'none',
            }}
          >
            <Box sx={{ backgroundColor: '#f1f4f8', borderBottom: '1px solid #dde3e8' }} />
            {[0, 3, 6, 9, 12, 15, 18, 21].map((hour) => (
              <Box
                key={hour}
                sx={{
                  gridColumn: 'span 3',
                  fontSize: '0.75rem',
                  color: 'text.secondary',
                  textAlign: 'center',
                  py: 0.75,
                  backgroundColor: '#f1f4f8',
                  borderBottom: '1px solid #dde3e8',
                  borderLeft: '1px solid #dde3e8',
                }}
              >
                {`${String(hour).padStart(2, '0')}:00`}
              </Box>
            ))}
            {dayLabels.map((label, day) => (
              <Box key={`${label}-${day}`} sx={{ display: 'contents' }}>
                <Box
                  sx={{
                    fontSize: '0.8125rem',
                    color: 'text.secondary',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    height: 36,
                    borderBottom: day < 6 ? '1px solid #eef1f5' : 'none',
                  }}
                >
                  {label}
                </Box>
                {hours.map((hour) => (
                  <Box
                    key={hour}
                    role="button"
                    aria-label={`Day ${day + 1} hour ${hour}`}
                    onPointerDown={(event) => {
                      if (disabled) return;
                      event.preventDefault();
                      paintRef.current = !isSet(day, hour);
                      setCell(day, hour, paintRef.current);
                    }}
                    onPointerEnter={() => {
                      if (!disabled && paintRef.current !== null) {
                        setCell(day, hour, paintRef.current);
                      }
                    }}
                    sx={{
                      height: 36,
                      cursor: disabled ? 'default' : 'pointer',
                      backgroundColor: isSet(day, hour)
                        ? theme.palette.primary.main
                        : 'transparent',
                      opacity: isSet(day, hour) ? 0.75 : 1,
                      borderLeft: hour % 3 === 0 ? '1px solid #dde3e8' : '1px solid #f1f4f8',
                      borderBottom: day < 6 ? '1px solid #eef1f5' : 'none',
                      '&:hover': disabled
                        ? {}
                        : { boxShadow: 'inset 0 0 0 2px rgba(37, 99, 235, 0.35)' },
                    }}
                  />
                ))}
              </Box>
            ))}
          </Box>
        </Box>
      </Box>
      <span className={classes.note}>
        {note || 'Click or drag over the grid to choose when the alert notifies.'} Times are in{' '}
        {timezone}.
      </span>
    </div>
  );
};

export default ScheduleTab;
