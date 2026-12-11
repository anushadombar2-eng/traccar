import ApiCollectionPage from './ApiCollectionPage';

const TasksPage = () => (
  <ApiCollectionPage
    title="Tasks"
    subtitle="Plan and track fleet tasks"
    endpoint="api/tasks"
    fields={[
      { name: 'title', label: 'Task', required: true },
      { name: 'deviceId', label: 'Object', type: 'device' },
      { name: 'dueDate', label: 'Due date', type: 'date' },
      {
        name: 'status',
        label: 'Status',
        type: 'select',
        options: ['Pending', 'In progress', 'Failed', 'Completed'],
        defaultValue: 'Pending',
      },
      { name: 'description', label: 'Notes', type: 'textarea' },
    ]}
    columns={[
      { name: 'title', label: 'Task' },
      { name: 'deviceId', label: 'Object' },
      { name: 'dueDate', label: 'Due date' },
      { name: 'status', label: 'Status' },
    ]}
  />
);

export default TasksPage;
