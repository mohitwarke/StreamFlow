1. VIDsrc

a.
EMBED
/embed/movie/{id}
Movie
# Movie Embed URL
GET https://vidsrc.mov/embed/movie/{id}

# IMDB example
https://vidsrc.mov/embed/movie/tt17048514

# TMDB example
https://vidsrc.mov/embed/movie/927085

b.
EMBED
/embed/tv/{id}/{s}/{e}
TV Episode
# TV Episode Embed
GET https://vidsrc.mov/embed/tv/{id}/{season}/{ep}

# Example: Game of Thrones S1E5
https://vidsrc.mov/embed/tv/tt0944947/1/5

c.
API
/vapi/movie/{type}/{page}
List
# List Latest / Recently Added Movies
GET https://vidsrc.mov/vapi/movie/new
GET https://vidsrc.mov/vapi/movie/add

# With pagination
https://vidsrc.mov/vapi/movie/new/15

d.
API
/vapi/tv/{type}/{page}
List
# List Latest TV Shows
GET https://vidsrc.mov/vapi/tv/new
GET https://vidsrc.mov/vapi/tv/add/15

# Latest Episodes Feed
https://vidsrc.mov/vapi/episode/latest

e.
PARAM
?sub.info={json}
Subtitles
# Custom subtitle injection
?sub.info={sub_json_url}

# JSON format:
[
  { "file": "sub_en.vtt",
   "label": "English" }
]


REQUEST FLOW // LIVE

YOUR APP
→
VIDSRC API
→
CDN POOL
→
PLAYER

// Embed a movie in 3 lines
const id = "tt17048514";
const url = `https://vidsrc.mov/embed/movie/${id}`;
iframe.src = url;
// Latest movies feed response
{
  "status": 200,
  "type": "movie",
  "result": [
   {
     "imdb_id": "tt17048514",
     "tmdb_id": "927085",
     "quality": "1080p"
   }
  ]
}
// Knowledge Base



2. SuperEmbed

Let's get started.
We offer two types of implementation. Easy way and advanced way. In order to make our player work on your website the advanced way you need a server with PHP and cURL or file_get_contents enabled. You download our player php file and upload it to your website. This file calls our server for a player url and then redirects to it.

Simple way
Just paste url to iframe. No extra files needed. Works on all servers, even Blogger.

Request movie by IMDB id: https://multiembed.mov/?video_id=tt8385148
Request movie by TMDB id: https://multiembed.mov/?video_id=522931&tmdb=1
Request episode by IMDB id: https://multiembed.mov/?video_id=tt13157618&s=1&e=2
Request episode by TMDB id: https://multiembed.mov/?video_id=114472&tmdb=1&s=1&e=2

Paste these urls to iframe and the player will appear there. Just change imdb or tmdb id.
For IMDB id you can use tt0000000 or just number 0000000.
For season and episode parameters you can use s=1&e=1 or season=1&episode=1.
Don't forget to always include &tmdb=1 if using TMDB id.

NEW! Request VIP player
With this method you can request only VIP player (multi quality, fast HLS streaming, subtitles) with just one popup ad. If the requested movie/episode is not available with VIP player our normal player will be used.

Request movie by IMDB id: https://multiembed.mov/directstream.php?video_id=tt6791350
Request movie by TMDB id: https://multiembed.mov/directstream.php?video_id=447365&tmdb=1
Request episode by IMDB id: https://multiembed.mov/directstream.php?video_id=tt13157618&s=1&e=2
Request episode by TMDB id: https://multiembed.mov/directstream.php?video_id=114472&tmdb=1&s=1&e=2

Paste these urls to iframe and the player will appear there. Just change imdb or tmdb id.
For IMDB id you can use tt0000000 or just number 0000000.
For season and episode parameters you can use s=1&e=1 or season=1&episode=1.
Don't forget to always include &tmdb=1 if using TMDB id.

You can Check if VIP player is available by adding &check=1. Returns 0 if not available and 1 if available.
Example: https://multiembed.mov/directstream.php?video_id=tt6791350&check=1

You can Add your own subtitles by adding &sub_url and &sub_label parameters. Your subtitles will appear first in list and autoplay. Must be urlencoded!
Example: https://multiembed.mov/directstream.php?video_id=tt6791350&sub_url=SUBTITLES_URL&sub_label=SUBTITLES_LABEL