#include <cassert>
#include <cwchar>
#include <string>

int main() {
    assert(std::char_traits<wchar_t>::eof() == WEOF);
    return 0;
}
