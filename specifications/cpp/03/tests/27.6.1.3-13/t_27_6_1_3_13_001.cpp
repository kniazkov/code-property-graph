#include <sstream>

int main() {
    std::istringstream is(",x");
    std::stringbuf sb;
    is.get(sb, ',');
    return (is.rdstate() & std::ios_base::failbit) ? 0 : 1;
}
