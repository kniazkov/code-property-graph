#include <locale>
#include <sstream>

int main() {
    std::ostringstream os;
    std::locale loc = std::locale::classic();
    os.imbue(loc);
    return (os.getloc() == loc) ? 0 : 1;
}
