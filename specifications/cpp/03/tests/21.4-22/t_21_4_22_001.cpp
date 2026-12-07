#include <cassert>
#include <cwchar>

int main() {
    wchar_t buf[4];
    buf[0] = L'a';
    buf[1] = L'b';
    buf[2] = L'c';
    buf[3] = L'\0';
    const wchar_t* cs = buf;
    const wchar_t* r1 = std::wmemchr(cs, L'b', 3);
    wchar_t* r2 = std::wmemchr(buf, L'b', 3);
    assert(r1 == buf + 1);
    assert(r2 == buf + 1);
    return 0;
}
