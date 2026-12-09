#include <sstream>

int main() {
    std::stringbuf buf("abc");
    std::streampos p = buf.pubseekoff(10, std::ios_base::beg, std::ios_base::in);
    return (p == std::streampos(std::streamoff(-1))) ? 0 : 1;
}
