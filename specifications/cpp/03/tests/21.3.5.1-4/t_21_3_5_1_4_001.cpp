#include <cassert>
#include <string>

int main() {
    std::string s("ab");
    s += 'c';
    assert(s == "abc");
    return 0;
}
