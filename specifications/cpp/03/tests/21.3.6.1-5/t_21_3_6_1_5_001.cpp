#include <cassert>
#include <string>

int main() {
    std::string s("abcabc");
    assert(s.find("bc") == 1);
    return 0;
}
