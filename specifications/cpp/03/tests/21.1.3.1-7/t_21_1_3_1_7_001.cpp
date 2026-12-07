#include <cassert>
#include <cstdio>
#include <string>

int main() {
    assert(std::char_traits<char>::eof() == EOF);
    return 0;
}
