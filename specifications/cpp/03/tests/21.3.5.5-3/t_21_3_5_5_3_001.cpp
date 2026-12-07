#include <cassert>
#include <string>

int main() {
    std::string s("abcdef");
    s.erase(1, 2);
    assert(s == "adef");
    return 0;
}
