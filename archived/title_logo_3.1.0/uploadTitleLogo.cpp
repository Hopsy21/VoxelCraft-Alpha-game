// 3.1.0: the title logo "Dark deepstone" (logo 6) is a picture; decoded once per GL context.
#include "TitleLogo.inc"
void Game::uploadTitleLogo() {
    int w = 0, h = 0, n = 0;
    stbi_uc* px = stbi_load_from_memory(kTitleLogoPng, (int)sizeof(kTitleLogoPng), &w, &h, &n, 4);
    if (!px) return;
    std::vector<uint8_t> rgba(px, px + (size_t)w * h * 4);
    stbi_image_free(px);
    logoW_ = w, logoH_ = h;
    renderer_.setLogoTexture(rgba, w, h);
}
