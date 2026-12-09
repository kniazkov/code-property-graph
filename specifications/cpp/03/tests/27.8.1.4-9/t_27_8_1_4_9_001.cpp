#include <fstream>

int main() {
    std::filebuf fb;
    return (fb.sputc('x') == std::char_traits<char>::eof()) ? 0 : 1;
}
