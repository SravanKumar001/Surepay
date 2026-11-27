import { api } from './client'

export interface Me {
  user_id: string
  merchant_id: string
  email: string
  role: string
}

export interface MerchantProfile {
  id: string
  name: string
  card_fee_bps: number
  upi_fee_bps: number
  created_at: string
}

export function register(businessName: string, email: string, password: string): Promise<Me> {
  return api<Me>('POST', '/v1/auth/register', { business_name: businessName, email, password })
}

export function login(email: string, password: string): Promise<Me> {
  return api<Me>('POST', '/v1/auth/login', { email, password })
}

export function logout(): Promise<void> {
  return api<void>('POST', '/v1/auth/logout')
}

export function me(): Promise<Me> {
  return api<Me>('GET', '/v1/auth/me')
}

export function getMerchantProfile(): Promise<MerchantProfile> {
  return api<MerchantProfile>('GET', '/v1/merchants/me')
}

export function updateMerchantProfile(
  name: string,
  cardFeeBps: number,
  upiFeeBps: number,
): Promise<MerchantProfile> {
  return api<MerchantProfile>('PATCH', '/v1/merchants/me', {
    name,
    card_fee_bps: cardFeeBps,
    upi_fee_bps: upiFeeBps,
  })
}
