import Box from '@mui/material/Box'
import Button from '@mui/material/Button'
import Paper from '@mui/material/Paper'
import Stack from '@mui/material/Stack'
import Typography from '@mui/material/Typography'
import { useCallback, useEffect, useState } from 'react'
import {
  accessTokensApi,
  type AppZugangMitToken,
  type AppZugangZeile,
  type CreatedAccessToken,
} from '../api/accessTokens'
import { apiErrorMessage } from '../api/client'
import { formatierer } from '../i18n/format'
import { useSprache, useT } from '../i18n/SpracheContext'
import { useSnackbar } from './SnackbarProvider'
import {
  ZugangKlartext,
  ZugangRueckfrage,
  ZugangsArtZeile,
  type ZugangAktion,
} from './ZugangBausteine'

/**
 * Verwaltung des Zugangs der Desktop-App (Plan #2100; Plan #2206, E3, E4): zeigt die Zeilen, die der
 * Server liefert — je Board, in dessen Projekt der Angemeldete Owner, Admin oder Kunde ist, die
 * eigene Zeile, für einen Owner oder Admin darunter die Zugänge der anderen Personen am Board. Ein
 * Board kann darum mehrere Zeilen haben. Der Klartext steht nur im Zustand dieses Abschnitts, bis er
 * geschlossen wird; die Liste liefert ihn nie.
 */
export function AppZugangSection() {
  const ta = useT().ADMINISTRATION
  const t = ta.APP_ZUGANG
  const { sprache } = useSprache()
  const notify = useSnackbar()

  const [zeilen, setZeilen] = useState<AppZugangZeile[] | null>(null)
  const [aktion, setAktion] = useState<ZugangAktion | null>(null)
  const [erzeugt, setErzeugt] = useState<CreatedAccessToken | null>(null)

  const ladenFehlgeschlagen = t.LADEN_FEHLGESCHLAGEN
  const laden = useCallback(() => {
    accessTokensApi
      .listApp()
      .then(setZeilen)
      .catch((e: unknown) => notify(apiErrorMessage(e, ladenFehlgeschlagen), 'error'))
  }, [notify, ladenFehlgeschlagen])

  useEffect(laden, [laden])

  const ort = (z: AppZugangZeile) => t.ORT(z.projectName, z.boardName)

  const anlegen = (z: AppZugangZeile) =>
    setAktion({
      titel: t.ANLEGEN_TITEL,
      frage: t.ANLEGEN_FRAGE(ort(z)),
      bestaetigen: t.ANLEGEN,
      ausfuehren: () => accessTokensApi.createApp(z.projectId, z.boardId),
    })

  const erneuern = (z: AppZugangMitToken) =>
    setAktion({
      titel: t.ERNEUERN_TITEL,
      frage: t.ERNEUERN_FRAGE(ort(z)),
      bestaetigen: t.ERNEUERN,
      ausfuehren: () => accessTokensApi.renewApp(z.tokenId),
    })

  const widerrufen = (z: AppZugangMitToken) =>
    setAktion({
      titel: t.WIDERRUFEN_TITEL,
      frage: t.WIDERRUFEN_FRAGE(ort(z)),
      bestaetigen: t.WIDERRUFEN,
      ausfuehren: () => accessTokensApi.revokeApp(z.tokenId).then(() => null),
    })

  const erledigt = (ergebnis: CreatedAccessToken | null) => {
    if (ergebnis !== null) {
      setErzeugt(ergebnis)
    }
    setAktion(null)
    laden()
  }

  const datum = formatierer(sprache).datum

  const angaben = (z: AppZugangMitToken) =>
    [
      t.INHABER(z.inhaberName),
      t.ANGELEGT_AM(datum(z.createdAt)),
      z.lastUsedAt === null ? ta.NIE_BENUTZT : ta.ZULETZT_BENUTZT(datum(z.lastUsedAt)),
    ].join(t.TRENNER)

  return (
    <Paper variant="outlined" sx={{ p: 2 }}>
      <Stack spacing={1.5}>
        <Typography variant="h6" component="h2">
          {t.TITEL}
        </Typography>
        <Typography variant="body2" color="text.secondary">
          {t.HINWEIS}
        </Typography>

        {erzeugt && (
          <ZugangKlartext
            key={erzeugt.id}
            meldung={ta.TOKEN_ERZEUGT(erzeugt.name)}
            klartext={erzeugt.plaintext}
            onSchliessen={() => setErzeugt(null)}
          />
        )}

        {zeilen?.length === 0 && (
          <Typography variant="body2" color="text.secondary">
            {t.KEINE_ZEILEN}
          </Typography>
        )}

        {zeilen !== null && zeilen.length > 0 && (
          <Stack spacing={0.75}>
            {zeilen.map((z) => (
              <Box
                key={`${z.boardId}-${z.tokenId ?? 'eigene'}`}
                sx={{
                  display: 'flex',
                  alignItems: 'center',
                  flexWrap: 'wrap',
                  gap: 1.5,
                  border: 1,
                  borderColor: 'divider',
                  borderRadius: (theme) => `${theme.shape.borderRadius}px`,
                  px: 1.5,
                  py: 1,
                }}
              >
                <Box sx={{ flexGrow: 1, minWidth: 0 }}>
                  <Typography variant="body2" sx={{ fontWeight: 500 }}>
                    {ort(z)}
                  </Typography>
                  <Typography variant="caption" color="text.secondary" sx={{ display: 'block' }}>
                    {z.tokenId === null ? t.KEIN_ZUGANG : angaben(z)}
                  </Typography>
                  <ZugangsArtZeile art={z.art} />
                </Box>
                {z.tokenId === null ? (
                  <Button
                    variant="outlined"
                    size="small"
                    aria-label={t.ANLEGEN_ARIA(ort(z))}
                    onClick={() => anlegen(z)}
                  >
                    {t.ANLEGEN}
                  </Button>
                ) : (
                  <Stack direction="row" spacing={1}>
                    {z.eigener && (
                      <Button
                        variant="outlined"
                        size="small"
                        aria-label={t.ERNEUERN_ARIA(ort(z))}
                        onClick={() => erneuern(z)}
                      >
                        {t.ERNEUERN}
                      </Button>
                    )}
                    <Button
                      variant="outlined"
                      size="small"
                      aria-label={t.WIDERRUFEN_ARIA(ort(z))}
                      onClick={() => widerrufen(z)}
                    >
                      {t.WIDERRUFEN}
                    </Button>
                  </Stack>
                )}
              </Box>
            ))}
          </Stack>
        )}
      </Stack>

      {aktion && (
        <ZugangRueckfrage
          aktion={aktion}
          onAbbrechen={() => setAktion(null)}
          onErledigt={erledigt}
          onFehlgeschlagen={laden}
        />
      )}
    </Paper>
  )
}
