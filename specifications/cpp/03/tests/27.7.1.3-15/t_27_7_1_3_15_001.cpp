#include <sstream>

int main() {
    std::stringbuf buf("abcdef");
    std::streampos p = buf.pubseekpos(std::streampos(4), std::ios_base::in);
    return (p == std::streampos(4)) ? 0 : 1;
}
