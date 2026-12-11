import { createContext, use } from 'react';

// openObjectDialog({ deviceId, uniqueId, onSaved }) opens the add/edit object dialog.
export const ObjectDialogContext = createContext({ openObjectDialog: () => {} });

export const useObjectDialog = () => use(ObjectDialogContext);
