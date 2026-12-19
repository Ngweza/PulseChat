INSERT INTO public.users (id, username, password_hash) VALUES ('942fc0a4-daac-487b-a818-9b3574586eb3', 'PulseBot', 'LOGIN_DISABLED') ON CONFLICT (id) DO NOTHING;
