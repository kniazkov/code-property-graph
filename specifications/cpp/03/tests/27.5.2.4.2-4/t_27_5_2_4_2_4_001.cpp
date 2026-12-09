#include <streambuf>

struct B : std::streambuf {};

int main() {
    B b;
    std::streampos p = b.pubseekoff(0, std::ios_base::beg);
    return (p == std::streampos(std::streamoff(-1))) ? 0 : 1;
}
