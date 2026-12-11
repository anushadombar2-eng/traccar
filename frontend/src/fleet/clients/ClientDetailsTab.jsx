import { DateInput, SelectInput, TextInput, useFieldStyles } from '../objects/dialog/fields';

// "Client" tab: personal details, stored as client.* user attributes like in the GPSWOX API.
const ClientDetailsTab = ({ client, setClient, companies }) => {
  const { classes } = useFieldStyles();
  const setValue = (key, value) => setClient((previous) => ({ ...previous, [key]: value }));

  return (
    <div className={classes.stack}>
      <div className={classes.grid}>
        <TextInput
          label="First name"
          value={client.first_name}
          onChange={(value) => setValue('first_name', value)}
          placeholder="Insert first name..."
        />
        <TextInput
          label="Last name"
          value={client.last_name}
          onChange={(value) => setValue('last_name', value)}
          placeholder="Insert last name..."
        />
        <TextInput
          label="Personal code"
          value={client.personal_code}
          onChange={(value) => setValue('personal_code', value)}
          placeholder="Insert personal code..."
        />
        <DateInput
          label="Birth date"
          value={client.birth_date}
          onChange={(value) => setValue('birth_date', value)}
        />
      </div>
      <TextInput
        label="Address"
        value={client.address}
        onChange={(value) => setValue('address', value)}
        placeholder="Insert address..."
      />
      <TextInput
        label="Comment"
        multiline
        value={client.comment}
        onChange={(value) => setValue('comment', value)}
        placeholder="Insert comment..."
      />
      {companies && (
        <SelectInput
          label="Company"
          value={client.company_id ? Number(client.company_id) : ''}
          onChange={(value) => setValue('company_id', value ? String(value) : '')}
          options={companies.map((company) => ({ value: company.id, label: company.name }))}
          placeholder="Select company..."
          clearable
          helper={
            companies.length ? null : 'No companies yet. Companies are managed through the API.'
          }
        />
      )}
    </div>
  );
};

export default ClientDetailsTab;
