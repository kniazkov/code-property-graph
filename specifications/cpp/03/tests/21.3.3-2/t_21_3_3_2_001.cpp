#include <cassert>
#include <string>

int main() {
    std::string s("abcd");
    assert(s.length() == s.size());
    return 0;
}
