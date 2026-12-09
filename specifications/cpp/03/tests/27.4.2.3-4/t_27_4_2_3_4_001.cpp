#include <locale>
#include <sstream>

int main() {
    std::ostringstream os;
    std::locale loc = os.getloc();
    return (loc == std::locale()) ? 0 : 1;
}
