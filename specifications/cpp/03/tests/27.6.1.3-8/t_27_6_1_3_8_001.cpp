#include <cstring>
#include <sstream>

int main() {
    std::istringstream is(",x");
    char buf[8];
    is.get(buf, 8, ',');
    return ((is.rdstate() & std::ios_base::failbit) && std::strcmp(buf, "") == 0) ? 0 : 1;
}
