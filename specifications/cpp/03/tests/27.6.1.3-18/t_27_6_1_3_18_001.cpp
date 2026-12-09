#include <cstring>
#include <sstream>

int main() {
    std::istringstream is("abc");
    char buf[3];
    is.getline(buf, 3);
    return (std::strcmp(buf, "ab") == 0 && (is.rdstate() & std::ios_base::failbit)) ? 0 : 1;
}
