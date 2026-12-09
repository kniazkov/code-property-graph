#include <sstream>

int main() {
    std::istringstream is("");
    char buf[8];
    is >> buf;
    return (is.rdstate() & std::ios_base::failbit) ? 0 : 1;
}
