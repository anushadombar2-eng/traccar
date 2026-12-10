import LocalCollectionPage from './LocalCollectionPage';

const ExpensesPage = () => (
  <LocalCollectionPage
    title="Expenses"
    subtitle="Track fleet expenses on this browser"
    storageKey="fleetExpenses"
    fields={[
      { name: 'name', label: 'Expense' },
      { name: 'deviceId', label: 'Object', type: 'device' },
      {
        name: 'category',
        label: 'Category',
        type: 'select',
        options: ['Fuel', 'Maintenance', 'Insurance', 'Toll', 'Other'],
        defaultValue: 'Fuel',
      },
      { name: 'amount', label: 'Amount', type: 'number' },
      { name: 'date', label: 'Date', type: 'date' },
    ]}
    columns={[
      { name: 'name', label: 'Expense' },
      { name: 'deviceId', label: 'Object' },
      { name: 'category', label: 'Category' },
      { name: 'amount', label: 'Amount' },
      { name: 'date', label: 'Date' },
    ]}
  />
);

export default ExpensesPage;
