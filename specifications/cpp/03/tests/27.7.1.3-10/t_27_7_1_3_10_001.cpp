#include <sstream>

int main() {
    std::stringbuf buf("abcdef");
    std::streampos p = buf.pubseekoff(2, std::ios_base::beg, std::ios_base::in);
    return (p == std::streampos(2)) ? 0 : 1;
}
