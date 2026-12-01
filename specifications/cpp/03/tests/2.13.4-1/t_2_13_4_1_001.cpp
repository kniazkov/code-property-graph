#include <cassert>

int main() {
    const char* narrow = "abc";
    const wchar_t* wide = L"abc";
    assert(narrow[0] == 'a');
    assert(wide[0] == L'a');
    assert(sizeof("abc") == 4);
    return 0;
}
