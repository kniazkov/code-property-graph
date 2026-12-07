#include <cassert>
#include <string>

int main() {
    std::string s("abcd");
    assert(s.size() == 4);
    assert(s.capacity() >= s.size());
    assert(s == "abcd");
    return 0;
}
