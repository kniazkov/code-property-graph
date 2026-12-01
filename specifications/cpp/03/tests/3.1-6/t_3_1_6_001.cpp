struct Complete {
    int value;
};

int main() {
    Complete object;
    object.value = 1;
    return object.value == 1 ? 0 : 1;
}
