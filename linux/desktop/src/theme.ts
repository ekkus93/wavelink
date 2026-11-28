import { createTheme } from "@mui/material/styles";
import tokens from "./tokens.json";

export type ThemeMode = "light" | "dark" | "system";
export function waveTheme(dark: boolean) {
  const t = dark ? tokens.dark : tokens.light;
  return createTheme({
    palette: {
      mode: dark ? "dark" : "light",
      primary: { main: t.primary, contrastText: t.onPrimary },
      secondary: { main: t.secondary, contrastText: t.onSecondary },
      background: { default: t.background, paper: t.surfaceContainer },
      text: { primary: t.onSurface, secondary: t.onSurfaceVariant },
      divider: t.outlineVariant, error: { main: t.error, contrastText: t.onError },
      success: { main: t.success }, warning: { main: t.warning }, info: { main: t.info },
    },
    typography: {
      fontFamily: '"Inter Variable", system-ui, sans-serif',
      h4: { fontFamily: '"Manrope Variable", sans-serif', fontWeight: 700, fontSize: "1.75rem" },
      h5: { fontFamily: '"Manrope Variable", sans-serif', fontWeight: 700, fontSize: "1.5rem" },
      h6: { fontFamily: '"Manrope Variable", sans-serif', fontWeight: 600, fontSize: "1.125rem" },
      button: { textTransform: "none", fontWeight: 600 },
    },
    shape: { borderRadius: 16 },
    components: {
      MuiButton: { styleOverrides: { root: { minHeight: 44, borderRadius: 999, paddingInline: 20 } }, defaultProps: { disableElevation: true } },
      MuiCard: { styleOverrides: { root: { borderRadius: 24, backgroundImage: "none", border: "1px solid " + t.outlineVariant, boxShadow: "none" } } },
      MuiListItemButton: { styleOverrides: { root: { minHeight: 44, borderRadius: 999 } } },
      MuiCssBaseline: { styleOverrides: { body: { margin: 0 }, ":focus-visible": { outline: "2px solid " + t.primary, outlineOffset: 3 }, "@media (prefers-reduced-motion: reduce)": { "*, *::before, *::after": { animationDuration: "0.01ms !important", transitionDuration: "0.01ms !important" } } } },
    },
  });
}
