#include <cassert>
#include <string>

int main() {
    std::string s("ab");
    s.push_back('c');
    assert(s == "abc");
    return 0;
}
