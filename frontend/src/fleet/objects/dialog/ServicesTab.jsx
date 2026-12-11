import { useState } from 'react';
import dayjs from 'dayjs';
import { Box, Button, Checkbox, Typography } from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import { useCatch } from '../../../reactHelper';
import fetchOrThrow from '../../../common/util/fetchOrThrow';
import { DateInput, SelectInput, TextInput, useFieldStyles } from './fields';

// Services are Traccar maintenance items linked to the object.
const serviceTypes = [
  { value: 'totalDistance', label: 'Odometer (km)', unit: 'km', factor: 1000 },
  { value: 'hours', label: 'Engine hours', unit: 'h', factor: 3600000 },
  { value: 'fixTime', label: 'Date', unit: 'days', factor: 86400000 },
];

const describe = (service) => {
  const type = serviceTypes.find((option) => option.value === service.type);
  if (!type) {
    return service.type;
  }
  const period = Math.round((service.period / type.factor) * 10) / 10;
  if (type.value === 'fixTime') {
    return `Every ${period} days from ${dayjs(service.start).format('YYYY-MM-DD')}`;
  }
  const start = Math.round((service.start / type.factor) * 10) / 10;
  return `Every ${period} ${type.unit} from ${start} ${type.unit}`;
};

const emptyForm = { name: '', type: 'totalDistance', start: '', period: '' };

const ServicesTab = ({ services, setServices, selected, setSelected }) => {
  const { classes } = useFieldStyles();
  const [form, setForm] = useState(emptyForm);
  const [adding, setAdding] = useState(false);

  const type = serviceTypes.find((option) => option.value === form.type);
  const valid = form.name.trim() && Number(form.period) > 0 && form.start !== '';

  const toggle = (serviceId, checked) => {
    setSelected((previous) => {
      const next = new Set(previous);
      if (checked) {
        next.add(serviceId);
      } else {
        next.delete(serviceId);
      }
      return next;
    });
  };

  const addService = useCatch(async () => {
    setAdding(true);
    try {
      const start =
        type.value === 'fixTime' ? dayjs(form.start).valueOf() : Number(form.start) * type.factor;
      const response = await fetchOrThrow('api/maintenance', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          name: form.name.trim(),
          type: type.value,
          start,
          period: Number(form.period) * type.factor,
          attributes: {},
        }),
      });
      const service = await response.json();
      setServices((previous) => [...previous, service]);
      toggle(service.id, true);
      setForm(emptyForm);
    } finally {
      setAdding(false);
    }
  });

  return (
    <div className={classes.stack}>
      <Box sx={{ border: '1px solid #dde3e8', borderRadius: 2, p: 1 }}>
        {services.map((service) => (
          <Box
            key={service.id}
            component="label"
            sx={{ display: 'flex', alignItems: 'center', gap: 1, py: 0.25 }}
          >
            <Checkbox
              size="small"
              checked={selected.has(service.id)}
              onChange={(event) => toggle(service.id, event.target.checked)}
            />
            <Box sx={{ minWidth: 0 }}>
              <Typography sx={{ fontSize: '0.875rem', fontWeight: 500 }} noWrap>
                {service.name}
              </Typography>
              <Typography sx={{ fontSize: '0.75rem', color: 'text.secondary' }} noWrap>
                {describe(service)}
              </Typography>
            </Box>
          </Box>
        ))}
        {!services.length && (
          <Typography sx={{ fontSize: '0.875rem', color: 'text.secondary', p: 1 }}>
            No services yet. Add the first one below.
          </Typography>
        )}
      </Box>
      <Typography sx={{ fontSize: '0.875rem', fontWeight: 700 }}>New service</Typography>
      <div className={classes.grid}>
        <TextInput
          label="Name"
          value={form.name}
          onChange={(value) => setForm({ ...form, name: value })}
          placeholder="Oil change, tyres, insurance..."
        />
        <SelectInput
          label="Type"
          value={form.type}
          onChange={(value) => setForm({ ...form, type: value || 'totalDistance', start: '' })}
          options={serviceTypes}
        />
        {type.value === 'fixTime' ? (
          <DateInput
            label="Start date"
            value={form.start}
            onChange={(value) => setForm({ ...form, start: value })}
          />
        ) : (
          <TextInput
            label={`Start (${type.unit})`}
            type="number"
            value={form.start}
            onChange={(value) => setForm({ ...form, start: value })}
            placeholder="0"
            htmlInput={{ min: 0, step: 'any' }}
          />
        )}
        <TextInput
          label={`Interval (${type.unit})`}
          type="number"
          value={form.period}
          onChange={(value) => setForm({ ...form, period: value })}
          placeholder={type.value === 'totalDistance' ? '10000' : '250'}
          htmlInput={{ min: 0, step: 'any' }}
        />
      </div>
      <Box>
        <Button
          variant="outlined"
          startIcon={<AddIcon />}
          disabled={!valid || adding}
          onClick={addService}
        >
          Add service
        </Button>
      </Box>
      <span className={classes.note}>
        Checked services are linked to this object when you press Save. A maintenance event is
        recorded each time a service is due.
      </span>
    </div>
  );
};

export default ServicesTab;
