#include <cassert>
#include <string>

int main() {
    std::string s("abc");
    s.clear();
    assert(s.empty());
    return 0;
}
