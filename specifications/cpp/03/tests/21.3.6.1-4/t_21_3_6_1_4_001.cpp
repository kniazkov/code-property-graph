#include <cassert>
#include <string>

int main() {
    std::string s("abcabc");
    assert(s.find("bc", 0, 2) == 1);
    return 0;
}
