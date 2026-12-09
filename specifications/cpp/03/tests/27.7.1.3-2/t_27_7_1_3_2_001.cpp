#include <sstream>

int main() {
    std::stringbuf buf("ab");
    buf.sbumpc();
    return (buf.sputbackc('a') == 'a' && buf.sgetc() == 'a') ? 0 : 1;
}
