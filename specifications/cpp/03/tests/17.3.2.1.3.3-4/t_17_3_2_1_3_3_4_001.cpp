#include <cassert>
#include <cwchar>

int main() {
    const wchar_t* s = L"ab";
    assert(std::wcscmp(s, L"ab") == 0);
    assert(s[2] == L'\0');
    return 0;
}
