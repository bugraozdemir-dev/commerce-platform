-- Spring Session şeması 100 karakter ayırıyor; e-postalarımız 254 karaktere kadar (uzun e-postayla giriş 500 verirdi).
ALTER TABLE SPRING_SESSION ALTER COLUMN PRINCIPAL_NAME TYPE VARCHAR(254);
