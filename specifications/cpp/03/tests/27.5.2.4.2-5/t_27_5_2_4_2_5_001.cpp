#include <sstream>

int main() {
    std::stringbuf buf("abcdef");
    std::streampos p = buf.pubseekpos(std::streampos(3), std::ios_base::in);
    return (p == std::streampos(3)) ? 0 : 1;
}
