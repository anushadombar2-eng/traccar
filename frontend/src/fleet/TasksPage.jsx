import LocalCollectionPage from './LocalCollectionPage';

const TasksPage = () => (
  <LocalCollectionPage
    title="Tasks"
    subtitle="Plan and track fleet tasks on this browser"
    storageKey="fleetTasks"
    fields={[
      { name: 'title', label: 'Task' },
      { name: 'deviceId', label: 'Object', type: 'device' },
      { name: 'dueDate', label: 'Due date', type: 'date' },
      {
        name: 'status',
        label: 'Status',
        type: 'select',
        options: ['Pending', 'In progress', 'Completed'],
        defaultValue: 'Pending',
      },
      { name: 'notes', label: 'Notes', type: 'textarea' },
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
