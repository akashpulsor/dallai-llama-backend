-- Who signed up for the card (AccountRelation): the bride, the groom, family, a friend or a wedding planner.
ALTER TABLE inv_account ADD COLUMN relation VARCHAR(20);
