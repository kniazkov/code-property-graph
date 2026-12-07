#include <cassert>
#include <string>

int main() {
    std::string s("abcdef");
    s.erase(s.begin() + 1, s.begin() + 3);
    assert(s == "adef");
    return 0;
}
