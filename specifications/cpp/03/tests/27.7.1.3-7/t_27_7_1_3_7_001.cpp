#include <sstream>

int main() {
    std::stringbuf buf("abc", std::ios_base::in);
    return (buf.sputc('x') == std::char_traits<char>::eof()) ? 0 : 1;
}
