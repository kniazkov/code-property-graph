#include <streambuf>

struct B : std::streambuf {};

int main() {
    B b;
    std::streampos p = b.pubseekpos(std::streampos(0));
    return (p == std::streampos(std::streamoff(-1))) ? 0 : 1;
}
