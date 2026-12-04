#include <cassert>
#include <string>

int f(std::string) { return 1; }
int f(std::wstring) { return 2; }

int main() {
    assert(f(std::string("a")) == 1);
    assert(f(std::wstring(L"a")) == 2);
    return 0;
}
