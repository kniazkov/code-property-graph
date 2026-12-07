#include <cassert>
#include <string>

int main() {
    std::string s("ab");
    std::string t("xxcdyy");
    std::string& r = s.append(t, 2, 2);
    assert(&r == &s);
    assert(s == "abcd");
    return 0;
}
