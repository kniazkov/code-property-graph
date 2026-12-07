#include <cassert>
#include <string>

int main() {
    std::string s("abcdef");
    assert(s.size() <= s.capacity());
    return 0;
}
