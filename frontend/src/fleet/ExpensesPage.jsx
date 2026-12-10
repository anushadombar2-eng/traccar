import ApiCollectionPage from './ApiCollectionPage';

const ExpensesPage = () => (
  <ApiCollectionPage
    title="Expenses"
    subtitle="Track fuel, maintenance, insurance, and other fleet costs"
    endpoint="api/expenses"
    fields={[
      { name: 'name', label: 'Expense', required: true },
      { name: 'deviceId', label: 'Object', type: 'device' },
      {
        name: 'category',
        label: 'Category',
        type: 'select',
        options: ['Fuel', 'Maintenance', 'Insurance', 'Toll', 'Other'],
        defaultValue: 'Fuel',
      },
      { name: 'amount', label: 'Amount', type: 'number' },
      { name: 'expenseDate', label: 'Date', type: 'date' },
      { name: 'notes', label: 'Notes', type: 'textarea' },
    ]}
    columns={[
      { name: 'name', label: 'Expense' },
      { name: 'deviceId', label: 'Object' },
      { name: 'category', label: 'Category' },
      { name: 'amount', label: 'Amount' },
      { name: 'expenseDate', label: 'Date' },
    ]}
  />
);

export default ExpensesPage;
