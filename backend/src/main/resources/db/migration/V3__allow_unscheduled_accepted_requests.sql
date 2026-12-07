-- An accepted request enters the clinic queue before staff assigns an appointment time.
ALTER TABLE appointments ALTER COLUMN scheduled_start DROP NOT NULL;
