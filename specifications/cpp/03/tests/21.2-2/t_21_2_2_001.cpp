#include <cassert>
#include <string>

int main() {
    std::string s("abc");
    std::wstring w(L"abc");
    assert(s.size() == 3);
    assert(w.size() == 3);
    return 0;
}
