int defined_object;
extern int declared_object;
int declared_function();

typedef int Integer;

int main() {
    defined_object = 1;
    return defined_object == 1 ? 0 : 1;
}
