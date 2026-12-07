import { createContext, useContext } from 'react'
import { useLocalStorage } from '../../shared/hooks/useLocalStorage'

const CityContext = createContext(null)

/** The selected city drives almost every screen, exactly like BookMyShow. */
export function CityProvider({ children }) {
  const [city, setCity] = useLocalStorage('bookkaro.city', 'Mumbai')
  return <CityContext.Provider value={{ city, setCity }}>{children}</CityContext.Provider>
}

export const useCity = () => useContext(CityContext)
