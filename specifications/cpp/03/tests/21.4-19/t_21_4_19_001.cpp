#include <cassert>
#include <cwchar>

int main() {
    wchar_t buf[4];
    buf[0] = L'a';
    buf[1] = L'b';
    buf[2] = L'c';
    buf[3] = L'\0';
    assert(std::wcsrchr(buf, L'b') == buf + 1);
    return 0;
}
