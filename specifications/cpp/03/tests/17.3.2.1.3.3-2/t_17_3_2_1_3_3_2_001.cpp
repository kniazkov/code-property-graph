#include <cassert>

int main() {
    const wchar_t* s = L"abc";
    assert(s[3] == L'\0');
    return 0;
}
