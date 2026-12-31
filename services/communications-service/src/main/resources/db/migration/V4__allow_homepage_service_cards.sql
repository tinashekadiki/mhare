-- Author: Tinashe K
ALTER TABLE communication_items
  DROP CONSTRAINT ck_communication_item_kind,
  ADD CONSTRAINT ck_communication_item_kind
    CHECK (kind IN ('NEWS','NOTICE','ALERT','CAMPAIGN','LINK','EVENT','SERVICE_CARD'));
