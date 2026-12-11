import { useCallback, useMemo, useState } from 'react';
import { ObjectDialogContext } from './ObjectDialogContext';
import ObjectDialog from './dialog/ObjectDialog';

const ObjectDialogProvider = ({ children }) => {
  const [request, setRequest] = useState(null);

  const openObjectDialog = useCallback(
    ({ deviceId, uniqueId, onSaved } = {}) =>
      setRequest({ deviceId, uniqueId, onSaved, key: Date.now() }),
    [],
  );

  const value = useMemo(() => ({ openObjectDialog }), [openObjectDialog]);

  return (
    <ObjectDialogContext value={value}>
      {children}
      {request && (
        <ObjectDialog
          key={request.key}
          deviceId={request.deviceId}
          initialUniqueId={request.uniqueId}
          onSaved={request.onSaved}
          onClose={() => setRequest(null)}
        />
      )}
    </ObjectDialogContext>
  );
};

export default ObjectDialogProvider;
