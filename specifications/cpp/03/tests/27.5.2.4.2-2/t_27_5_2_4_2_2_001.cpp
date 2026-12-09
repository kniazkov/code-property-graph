#include <streambuf>

struct B : std::streambuf {};

int main() {
    B b;
    std::streambuf* r = b.pubsetbuf(0, 0);
    return (r == &b) ? 0 : 1;
}
