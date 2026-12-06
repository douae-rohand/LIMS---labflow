/**
 * axios.ts — Client HTTP centralisé (ApiClient).
 *
 * Contrat de sécurité :
 *  - withCredentials: true sur TOUTES les requêtes → le cookie HttpOnly
 *    refresh_token est envoyé automatiquement par le navigateur sur /api/auth/*.
 *  - L'accessToken est stocké dans session.ts (mémoire vive), jamais dans
 *    localStorage, sessionStorage ou un cookie accessible en JS.
 *  - Le refreshToken n'existe PAS en mémoire JS : le backend le lit depuis le cookie.
 *  - Un jeton n'est JAMAIS loggué (pas de console.log/error/warn sur un token).
 *
 * Notes backend intégrées :
 *  1. TENANT : tenantId est porté dans le JWT (claim "tenantId").
 *     setTenant() reste disponible pour l'en-tête X-Tenant-ID si le backend
 *     l'exige encore via TenantInterceptor.java.
 *  2. FORMAT DES RÉPONSES : le backend enveloppe dans ApiResponse<T>
 *     { success, message, data, timestamp }. Le déballage data est fait dans
 *     auth.ts (et les futurs modules métier), pas ici.
 *  3. FLUX AUTH : voir auth.ts pour le détail des endpoints.
 */

import axios, {
  type AxiosInstance,
  type AxiosRequestConfig,
  type AxiosError,
  type AxiosResponse,
  type InternalAxiosRequestConfig,
} from 'axios';
import { toast } from 'sonner';
import { getAccessToken, getSession, renouvelerSession, clearSession } from './session';
import type { RoleUtilisateur, SessionUser } from './session';

// ---------------------------------------------------------------------------
// Types internes
// ---------------------------------------------------------------------------

/** Extension de la config de requête pour marquer les relances post-401. */
interface RetryableRequestConfig extends InternalAxiosRequestConfig {
  _retry?: boolean;
}

/** Forme minimale attendue d'une réponse d'erreur du backend (ApiResponse). */
interface ErrorResponseBody {
  message?: unknown;
  code?: unknown;
  data?: unknown;
}

// ---------------------------------------------------------------------------
// Classe d'erreur publique
// ---------------------------------------------------------------------------

/**
 * Erreur normalisée émise par ApiClient.
 * Toutes les rejections passent par cette classe — jamais d'AxiosError brut côté consommateur.
 */
export class ApiError extends Error {
  public readonly status: number;
  public readonly code: string | undefined;
  public readonly data: unknown;

  constructor(status: number, message: string, code?: string, data?: unknown) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.code = code;
    this.data = data;
  }
}

// ---------------------------------------------------------------------------
// Gardes de type
// ---------------------------------------------------------------------------

function isErrorResponseBody(value: unknown): value is ErrorResponseBody {
  return value !== null && typeof value === 'object';
}

function extractErrorMessage(body: ErrorResponseBody, fallback: string): string {
  return typeof body.message === 'string' ? body.message : fallback;
}

function extractErrorCode(body: ErrorResponseBody): string | undefined {
  return typeof body.code === 'string' ? body.code : undefined;
}

/**
 * Cause réelle d'un échec sans message du serveur : délai dépassé, réseau coupé, serveur arrêté,
 * fichier trop lourd… plutôt qu'un « Serveur indisponible » qui ne dit pas quoi faire.
 */
function causeReelle(error: AxiosError, status: number): string {
  if (error.code === 'ECONNABORTED' || error.code === 'ETIMEDOUT' || /timeout/i.test(error.message)) {
    const secondes = error.config?.timeout ? Math.round(error.config.timeout / 1000) : null;
    return `Le serveur n'a pas répondu à temps${secondes ? ` (plus de ${secondes} s)` : ''}. `
      + "L'opération a peut-être abouti : actualisez la page avant de réessayer.";
  }
  if (error.code === 'ERR_CANCELED') return 'La requête a été annulée.';
  if (status === 0) {
    if (typeof navigator !== 'undefined' && navigator.onLine === false) {
      return 'Pas de connexion Internet : vérifiez votre réseau puis réessayez.';
    }
    return "Le serveur LabFlow est injoignable (arrêté, en redémarrage ou bloqué par le réseau). Réessayez dans un instant.";
  }
  switch (status) {
    case 400: return 'La requête est invalide : vérifiez les champs saisis.';
    case 401: return 'Votre session a expiré : reconnectez-vous.';
    case 403: return "Vous n'avez pas les droits pour cette action.";
    case 404: return "L'élément demandé est introuvable (supprimé ou lien périmé).";
    case 409: return "L'élément a été modifié entre-temps : actualisez la page.";
    case 413: return 'Le fichier envoyé est trop volumineux.';
    case 415: return "Ce type de fichier n'est pas accepté.";
    case 429: return 'Trop de tentatives : patientez un instant avant de réessayer.';
    // Le proxy de développement répond 500/502/504 quand le backend est arrêté
    case 500: return error.response?.data ? "Erreur interne du serveur : l'incident est enregistré dans ses journaux." : "Le serveur LabFlow est arrêté ou redémarre : réessayez dans un instant.";
    case 502:
    case 503: return 'Le serveur LabFlow est arrêté ou redémarre : réessayez dans un instant.';
    case 504: return "Le serveur LabFlow n'a pas répondu à temps (passerelle). Réessayez dans un instant.";
    default: return `Le serveur a refusé la requête (code ${status}).`;
  }
}

// ---------------------------------------------------------------------------
// Classe principale
// ---------------------------------------------------------------------------

export class ApiClient {
  private readonly http: AxiosInstance;

  /**
   * Tenant courant ajouté à chaque requête via X-Tenant-ID.
   * TODO(backend) : si le tenantId est porté dans le JWT, cet en-tête devient
   * redondant. Vérifier TenantInterceptor.java.
   */
  private currentTenant: string | null = null;

  /**
   * Promesse de refresh en cours. Partagée entre les requêtes concurrentes
   * pour éviter plusieurs appels /auth/refresh simultanés.
   */
  private refreshPromise: Promise<string> | null = null;

  /** Callback invoqué quand le refresh échoue (ex. rediriger vers /login). */
  private onAuthFailureCallback: (() => void) | null = null;

  /** Callback invoqué sur 403 PASSWORD_CHANGE_REQUIRED (rediriger vers /changer-mot-de-passe). */
  private onPasswordChangeRequiredCallback: (() => void) | null = null;

  // -------------------------------------------------------------------------
  // Construction
  // -------------------------------------------------------------------------

  constructor() {
    this.http = axios.create({
      baseURL: '/api',
      timeout: 10_000,
      // withCredentials: true est indispensable pour que le navigateur envoie
      // automatiquement le cookie HttpOnly refresh_token sur /api/auth/*.
      withCredentials: true,
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
    });

    this.registerRequestInterceptor();
    this.registerResponseInterceptor();
  }

  // -------------------------------------------------------------------------
  // Gestion de session (accessToken uniquement — refresh via cookie)
  // -------------------------------------------------------------------------

  /** Indique si un accessToken est disponible en mémoire. */
  hasToken(): boolean {
    return getAccessToken() !== null;
  }

  // -------------------------------------------------------------------------
  // Gestion du tenant
  // -------------------------------------------------------------------------

  /**
   * Définit le tenant courant ajouté à chaque requête via X-Tenant-ID.
   * Passer `null` pour supprimer l'en-tête.
   */
  setTenant(code: string | null): void {
    this.currentTenant = code;
  }

  // -------------------------------------------------------------------------
  // Callback d'échec d'authentification
  // -------------------------------------------------------------------------

  /**
   * Enregistre un callback appelé quand le refresh token est rejeté.
   * Typiquement : redirection vers la page de connexion.
   *
   * @example
   *   apiClient.setOnAuthFailure(() => navigate({ to: '/login' }));
   */
  setOnAuthFailure(callback: () => void): void {
    this.onAuthFailureCallback = callback;
  }

  /**
   * Enregistre un callback appelé sur 403 PASSWORD_CHANGE_REQUIRED.
   * Typiquement : redirection vers /changer-mot-de-passe.
   * La redirection est déclenchée une seule fois par réponse 403 (pas de boucle).
   */
  setOnPasswordChangeRequired(callback: () => void): void {
    this.onPasswordChangeRequiredCallback = callback;
  }

  // -------------------------------------------------------------------------
  // Méthodes HTTP génériques
  // -------------------------------------------------------------------------

  async get<T>(url: string, config?: AxiosRequestConfig): Promise<T> {
    const response = await this.http.get<T>(url, config);
    return response.data;
  }

  async post<T>(url: string, body?: unknown, config?: AxiosRequestConfig): Promise<T> {
    const response = await this.http.post<T>(url, body, config);
    return response.data;
  }

  async put<T>(url: string, body?: unknown, config?: AxiosRequestConfig): Promise<T> {
    const response = await this.http.put<T>(url, body, config);
    return response.data;
  }

  async patch<T>(url: string, body?: unknown, config?: AxiosRequestConfig): Promise<T> {
    const response = await this.http.patch<T>(url, body, config);
    return response.data;
  }

  async delete<T>(url: string, config?: AxiosRequestConfig): Promise<T> {
    const response = await this.http.delete<T>(url, config);
    return response.data;
  }

  async getBlob(url: string, timeout = 0): Promise<Blob> {
    const response = await this.http.get<Blob>(url, {
      responseType: "blob",
      timeout,
    });
    return response.data;
  }

  /**
   * POST utilisé UNIQUEMENT pour le refresh.
   * Retourne la réponse Axios brute (pas de déballage) pour que doRefresh()
   * puisse accéder à response.data.data.accessToken selon l'enveloppe ApiResponse.
   * Le cookie HttpOnly est envoyé automatiquement grâce à withCredentials.
   */
  async postForRefresh<T>(url: string): Promise<AxiosResponse<T>> {
    return this.http.post<T>(url);
  }

  // -------------------------------------------------------------------------
  // Upload multipart
  // -------------------------------------------------------------------------

  /**
   * Envoie un FormData en multipart/form-data et retourne la réponse typée T.
   *
   * @param url        Endpoint relatif (ex. "/demandes/42/pieces-jointes")
   * @param formData   Données du formulaire incluant le(s) fichier(s)
   * @param onProgress Callback optionnel avec le pourcentage d'avancement (0–100)
   * @param timeout    Timeout en ms (0 = sans limite, recommandé pour les gros fichiers)
   *
   * TODO(backend) : endpoint à créer — POST /demandes/{id}/pieces-jointes
   */
  async upload<T>(
    url: string,
    formData: FormData,
    onProgress?: (percentage: number) => void,
    timeout = 0,
  ): Promise<T> {
    const progressConfig = onProgress
      ? {
          onUploadProgress: (event: import('axios').AxiosProgressEvent) => {
            if (event.total !== undefined && event.total > 0) {
              onProgress(Math.round((event.loaded * 100) / event.total));
            }
          },
        }
      : {};

    const response = await this.http.post<T>(url, formData, {
      headers: { 'Content-Type': 'multipart/form-data' },
      timeout,
      ...progressConfig,
    });
    return response.data;
  }

  // -------------------------------------------------------------------------
  // Téléchargement de fichier
  // -------------------------------------------------------------------------

  /**
   * Télécharge un fichier depuis `url` et déclenche la sauvegarde dans le navigateur.
   * Le nom du fichier est extrait de l'en-tête Content-Disposition si présent.
   *
   * TODO(backend) : endpoint à créer — GET /rapports/{id}/pdf
   */
  async download(url: string, nomFichierParDefaut = 'fichier', timeout = 0): Promise<void> {
    const response = await this.http.get<Blob>(url, {
      responseType: 'blob',
      timeout,
    });

    const disposition: string =
      (response.headers as Record<string, string | undefined>)['content-disposition'] ?? '';

    const filenameMatch = /filename\*?=(?:UTF-8''|")?([^";]+)/i.exec(disposition);
    const filename =
      filenameMatch?.[1] !== undefined
        ? decodeURIComponent(filenameMatch[1].trim().replace(/^"|"$/g, ''))
        : nomFichierParDefaut;

    const objectUrl = URL.createObjectURL(response.data);
    const anchor = document.createElement('a');
    anchor.href = objectUrl;
    anchor.download = filename;
    document.body.appendChild(anchor);
    anchor.click();
    document.body.removeChild(anchor);
    URL.revokeObjectURL(objectUrl);
  }

  // -------------------------------------------------------------------------
  // Intercepteur de requête : Authorization header
  // -------------------------------------------------------------------------

  private registerRequestInterceptor(): void {
    this.http.interceptors.request.use(
      (config: InternalAxiosRequestConfig): InternalAxiosRequestConfig => {
        const token = getAccessToken();
        if (token !== null) {
          config.headers.set('Authorization', `Bearer ${token}`);
        }
        if (this.currentTenant !== null && this.currentTenant !== '') {
          config.headers.set('X-Tenant-ID', this.currentTenant);
        }
        return config;
      },
    );
  }

  // -------------------------------------------------------------------------
  // Intercepteur de réponse : normalisation erreur + refresh 401
  // -------------------------------------------------------------------------

  private registerResponseInterceptor(): void {
    this.http.interceptors.response.use(
      // Succès : passe-plat
      (response) => response,

      // Erreur
      async (error: AxiosError): Promise<never> => {
        const originalConfig = error.config as RetryableRequestConfig | undefined;
        const status = error.response?.status;

        // Endpoints d'auth exclus du refresh automatique
        const isAuthEndpoint =
          originalConfig?.url?.includes('/auth/login') === true ||
          originalConfig?.url?.includes('/auth/refresh') === true ||
          originalConfig?.url?.includes('/auth/logout') === true ||
          originalConfig?.url?.includes('/2fa/valider') === true ||
          originalConfig?.url?.includes('/2fa/renvoyer') === true ||
          originalConfig?.url?.includes('/auth/inscription') === true ||
          originalConfig?.url?.includes('/auth/activation/confirmer') === true ||
          originalConfig?.url?.includes('/auth/activation/renvoyer') === true ||
          originalConfig?.url?.includes('/auth/mot-de-passe/oublie') === true ||
          originalConfig?.url?.includes('/auth/mot-de-passe/reinitialiser') === true;

        // 403 PASSWORD_CHANGE_REQUIRED → rediriger vers /changer-mot-de-passe (une seule fois)
        if (status === 403) {
          const rawData = error.response?.data;
          if (
            isErrorResponseBody(rawData) &&
            extractErrorCode(rawData) === 'PASSWORD_CHANGE_REQUIRED' &&
            originalConfig?.url?.includes('/auth/mot-de-passe/changer') !== true
          ) {
            this.onPasswordChangeRequiredCallback?.();
          }
          if (
            !(isErrorResponseBody(rawData) && extractErrorCode(rawData) === 'PASSWORD_CHANGE_REQUIRED') &&
            originalConfig?.url?.includes('/auth/') !== true &&
            getSession() !== null
          ) {
            try {
              await this.doRefresh();
              toast.error("Votre accès a changé. Les permissions de la session ont été rechargées.");
            } catch {
              // Le refus d'origine reste affiché par l'appelant.
            }
          }
          return Promise.reject(this.toApiError(error));
        }

        // Tentative de refresh sur 401 (une seule fois par requête)
        if (
          status === 401 &&
          !isAuthEndpoint &&
          originalConfig !== undefined &&
          originalConfig._retry !== true
        ) {
          originalConfig._retry = true;

          try {
            const newAccessToken = await this.doRefresh();
            originalConfig.headers.set('Authorization', `Bearer ${newAccessToken}`);
            return this.http.request(originalConfig) as Promise<never>;
          } catch {
            // Refresh échoué : effacer la session et notifier l'application
            clearSession();
            this.onAuthFailureCallback?.();
            return Promise.reject(this.toApiError(error));
          }
        }

        return Promise.reject(this.toApiError(error));
      },
    );
  }

  // -------------------------------------------------------------------------
  // Refresh partagé (une seule promesse pour les requêtes concurrentes)
  // -------------------------------------------------------------------------

  /**
   * Déclenche un POST /auth/refresh.
   * Le refresh token voyage exclusivement dans le cookie HttpOnly :
   * aucun corps n'est envoyé, aucun refreshToken n'est lu en JS.
   *
   * @returns Le nouvel accessToken (string).
   */
  private doRefresh(): Promise<string> {
    if (this.refreshPromise !== null) {
      return this.refreshPromise;
    }

    this.refreshPromise = this.http
      .post<{ success: boolean; data: {
        accessToken: string;
        role?: RoleUtilisateur;
        tenantId?: string;
        mustChangePassword?: boolean;
        email?: string;
        nomComplet?: string;
        userId?: number;
        permissions?: string[];
      } }>('/auth/refresh')
      .then((response) => {
        const data = response.data.data;
        const courant = getSession()?.user;
        const user: SessionUser = {
          role: data.role ?? courant?.role ?? 'CLIENT',
          tenantId: data.tenantId ?? courant?.tenantId ?? '',
          mustChangePassword: data.mustChangePassword ?? courant?.mustChangePassword ?? false,
          email: data.email ?? courant?.email ?? '',
          nomComplet: data.nomComplet ?? courant?.nomComplet ?? '',
          userId: data.userId ?? courant?.userId ?? null,
          permissions: data.permissions ?? courant?.permissions ?? [],
        };
        renouvelerSession(data.accessToken, user);
        return data.accessToken;
      })
      .finally(() => {
        this.refreshPromise = null;
      });

    return this.refreshPromise;
  }

  // -------------------------------------------------------------------------
  // Normalisation d'une AxiosError en ApiError
  // -------------------------------------------------------------------------

  private toApiError(error: AxiosError): ApiError {
    const status = error.response?.status ?? 0;
    const rawData = error.response?.data;

    if (isErrorResponseBody(rawData) && typeof rawData.message === 'string' && rawData.message.trim()) {
      return new ApiError(
        status,
        extractErrorMessage(rawData, error.message),
        extractErrorCode(rawData),
        rawData.data,
      );
    }

    return new ApiError(status, causeReelle(error, status), isErrorResponseBody(rawData) ? extractErrorCode(rawData) : undefined);
  }
}

// ---------------------------------------------------------------------------
// Instance singleton exportée
// ---------------------------------------------------------------------------

/**
 * Instance unique de ApiClient utilisée dans toute l'application.
 *
 * Initialisation typique au démarrage (dans le composant racine ou après login) :
 *
 *   // Après login réussi :
 *   setSession(response.accessToken, toSessionUser(response));
 *
 *   // Callback de déconnexion forcée (refresh token expiré) :
 *   apiClient.setOnAuthFailure(() => navigate({ to: '/login' }));
 *
 *   // Tenant si nécessaire :
 *   apiClient.setTenant(user.tenantId);
 *
 * Restauration de session au rechargement :
 *   Appeler POST /api/auth/refresh au démarrage de l'application.
 *   Si réussi → setSession(newAccessToken, userFromJwt).
 *   Si échoué → l'utilisateur doit se reconnecter (cookie expiré / révoqué).
 */
export const apiClient = new ApiClient();
export default apiClient;
