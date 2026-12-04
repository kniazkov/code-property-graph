#include <cassert>
#include <string>
#include <locale>

int main() {
    std::string narrow("abc");
    std::wstring wide(L"abc");
    std::locale loc("");
    assert(narrow.size() == 3);
    assert(wide.size() == 3);
    (void)loc;
    return 0;
}
