#include <sstream>

int main() {
    std::stringbuf buf("abcdef");
    buf.pubseekoff(2, std::ios_base::beg, std::ios_base::in);
    std::streampos p = buf.pubseekoff(1, std::ios_base::cur, std::ios_base::in);
    return (p == std::streampos(3)) ? 0 : 1;
}
