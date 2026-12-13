-- One price (₹1,999, set in InvitationProperties) covers every design for now; premium design
-- prices are decided later and set per template here.
UPDATE inv_template SET price_paise = 0, updated_at = now() WHERE code = 'temple-gold' AND kind = 'INVITATION';
