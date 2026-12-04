#include <cassert>
#include <cwchar>

int main() {
    assert(std::wcslen(L"abc") == 3);
    assert(std::wcslen(L"") == 0);
    return 0;
}
