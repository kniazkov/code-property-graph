#include <streambuf>

struct B : std::streambuf {};

int main() {
    B b;
    return (b.sgetc() == std::char_traits<char>::eof()) ? 0 : 1;
}
