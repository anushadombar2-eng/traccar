import { createContext, use } from 'react';

export const GpswoxLayoutContext = createContext(false);

export const useGpswoxLayout = () => use(GpswoxLayoutContext);
