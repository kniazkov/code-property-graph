#include <sstream>

int main() {
    std::stringbuf buf("ab");
    return (buf.sungetc() == std::char_traits<char>::eof()) ? 0 : 1;
}
