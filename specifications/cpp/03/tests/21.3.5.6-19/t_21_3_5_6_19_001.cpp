#include <cassert>
#include <string>

int main() {
    std::string s("abcdef");
    s.replace(s.begin() + 1, s.begin() + 3, 2, 'X');
    assert(s == "aXXdef");
    return 0;
}
