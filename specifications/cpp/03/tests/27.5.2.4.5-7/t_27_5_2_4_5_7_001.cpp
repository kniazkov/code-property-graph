#include <streambuf>

struct B : std::streambuf {};

int main() {
    B b;
    return (b.sputc('x') == std::char_traits<char>::eof()) ? 0 : 1;
}
