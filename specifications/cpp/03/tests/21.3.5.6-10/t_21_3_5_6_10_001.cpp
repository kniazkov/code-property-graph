#include <cassert>
#include <string>

int main() {
    std::string s("abcdef");
    s.replace(1, 2, 2, 'X');
    assert(s == "aXXdef");
    return 0;
}
