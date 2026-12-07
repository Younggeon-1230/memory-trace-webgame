-- 이미 만들어 둔 개발 DB에 용의자 도감 설명을 넣는다. 사람이 한 번 실행한다. (새 DB는 docs/02_sample.sql에 포함)
-- 한글이 있으므로 MySQL Workbench에서 열거나, mysql --default-character-set=utf8mb4 로 접속해 source 로 실행한다.
-- 다시 실행해도 같은 결과가 된다.
USE metamong_case;

START TRANSACTION;

-- 고라파덕: 기존 특징 행의 도감 원문 교체
UPDATE pokemon_trait
   SET description    = '사용한 기억이 없는 이상한 힘',
       source_text    = '이상한 힘을 지니고 있지만 사용할 때의 기억이 없으므로 항상 고개를 갸웃거리고 있다.',
       source_version = 'pearl'
 WHERE pokemon_id = 54 AND trait_code = 'HEADACHE_SURGE';

-- 도감 설명이 없던 9마리 (파이리·브케인은 기존 행의 원문을 그대로 쓴다)
INSERT INTO pokemon_trait (pokemon_id, trait_code, description, source_type, source_text, source_version, is_judgment) VALUES
(93,  'POKEDEX_FLAVOR', '벽 속에 숨어 상대를 관찰한다',     'POKEDEX', '어떤 장애물도 빠져나갈 수 있다. 벽 속에 숨어들어 상대의 모습을 관찰한다.', 'diamond', FALSE),
(64,  'POKEDEX_FLAVOR', '주변에서 이상한 일이 일어난다',    'POKEDEX', '윤겔라가 근처에 있으면 시계가 거꾸로 도는 등 이상한 일들이 일어나는 듯하다.', 'lets-go-pikachu', FALSE),
(200, 'POKEDEX_FLAVOR', '흐느끼는 듯한 소리로 장난친다',    'POKEDEX', '아무도 없는 방에서 흐느껴 우는 듯한 소리가 들린다면 그것은 무우마의 장난임에 틀림없다.', 'moon', FALSE),
(7,   'POKEDEX_FLAVOR', '등껍질에 목을 감추고 물대포를 쏜다', 'POKEDEX', '기다란 목을 등껍질 속에 감춘 다음 기세 좋게 물대포를 발사한다.', 'sword', FALSE),
(81,  'POKEDEX_FLAVOR', '전선에 붙어 전기를 먹는다',        'POKEDEX', '전선에 들러붙어 전기를 먹고 있다. 정전되면 누전차단기를 살펴보자. 코일이 빽빽이 들러붙어 있을지도 모른다.', 'omega-ruby', FALSE),
(133, 'POKEDEX_FLAVOR', '돌의 방사선에 몸이 변이한다',      'POKEDEX', '불규칙한 유전자를 가졌다. 돌에서 나오는 방사선에 의해 몸이 돌연변이를 일으킨다.', 'violet', FALSE),
(29,  'POKEDEX_FLAVOR', '냄새에 민감하고 수염으로 바람을 읽는다', 'POKEDEX', '수컷보다 냄새에 민감하다. 수염으로 바람의 방향을 확인하면서 흘러온 냄새로 먹이를 찾는다.', 'sword', FALSE),
(263, 'POKEDEX_FLAVOR', '지그재그로 걸으며 보물을 찾는다',  'POKEDEX', '지그재그로 걸어서 풀숲이나 땅에 묻혀 있는 보물을 찾아내는 것이 특기인 포켓몬이다.', 'diamond', FALSE),
(21,  'POKEDEX_FLAVOR', '날개가 짧아 멀리 날지 못한다',     'POKEDEX', '날개가 짧아서 먼 거리를 날지 못한다. 쉴 새 없이 움직이며 벌레포켓몬을 쪼아 댄다.', 'ultra-moon', FALSE)
AS added
ON DUPLICATE KEY UPDATE
    description    = added.description,
    source_text    = added.source_text,
    source_version = added.source_version;

COMMIT;

-- 확인: 12행, 포켓몬마다 1행
SELECT pokemon_id, trait_code, source_version, is_judgment, source_text FROM pokemon_trait ORDER BY pokemon_id;
